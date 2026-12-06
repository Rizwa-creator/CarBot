package com.carbot.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;

public class LoginActivity extends AppCompatActivity {

    private static final String TAG = "CarBotLogin";

    private View btnGoogle;
    private View btnContent;
    private View progress;
    private TextView tvError;
    private CredentialManager credentialManager;
    private CancellationSignal cancellation;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (new SessionManager(this).isLoggedIn()) {   // safety net: never show login to a signed-in user
            openMain();
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_login);
        UiUtils.applyInsets(findViewById(R.id.root));
        UiUtils.gradientText(findViewById(R.id.tvBrand));

        btnGoogle = findViewById(R.id.btnGoogle);
        btnContent = findViewById(R.id.btnContent);
        progress = findViewById(R.id.progress);
        tvError = findViewById(R.id.tvError);
        credentialManager = CredentialManager.create(this);

        btnGoogle.setOnClickListener(v -> signInWithGoogle());
    }

    private void signInWithGoogle() {
        String webClientId = getString(R.string.google_web_client_id).trim();
        if (webClientId.isEmpty()) {
            showError(R.string.err_not_configured);
            return;
        }
        setLoading(true);

        GetSignInWithGoogleOption option = new GetSignInWithGoogleOption
                .Builder(webClientId)
                .build();
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build();

        cancellation = new CancellationSignal();
        credentialManager.getCredentialAsync(
                this, request, cancellation,
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        if (isFinishing() || isDestroyed()) return;
                        handleCredential(result.getCredential());
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        if (isFinishing() || isDestroyed()) return;
                        setLoading(false);
                        Log.e(TAG, "Google sign-in failed: " + e.getMessage(), e);
                        if (e instanceof GetCredentialCancellationException) return; // user closed the sheet
                        showError(e instanceof NoCredentialException
                                ? R.string.err_no_account
                                : R.string.err_sign_in_failed);
                    }
                });
    }

    private void handleCredential(Credential credential) {
        if (credential instanceof CustomCredential
                && GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            try {
                GoogleIdTokenCredential google = GoogleIdTokenCredential.createFrom(
                        credential.getData());
                // google.getIdToken() is the signed proof of identity; send it to your backend
                // (if you add one) and verify it there before trusting the user server-side.
                String name = google.getDisplayName() != null
                        ? google.getDisplayName() : getString(R.string.default_user_name);
                String photo = google.getProfilePictureUri() != null
                        ? google.getProfilePictureUri().toString() : "";
                new SessionManager(this).save(name, google.getId(), photo);
                openMain();
            } catch (Exception e) {
                Log.e(TAG, "Could not parse Google credential", e);
                setLoading(false);
                showError(R.string.err_bad_token);
            }
        } else {
            Log.e(TAG, "Unexpected credential type: " + credential.getType());
            setLoading(false);
            showError(R.string.err_sign_in_failed);
        }
    }

    private void openMain() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }

    private void setLoading(boolean loading) {
        btnGoogle.setEnabled(!loading);                       // blocks double taps
        btnContent.setVisibility(loading ? View.INVISIBLE : View.VISIBLE);
        progress.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) tvError.setVisibility(View.GONE);
    }

    private void showError(@StringRes int message) {
        tvError.setText(message);
        tvError.setVisibility(View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        if (cancellation != null) cancellation.cancel();
        super.onDestroy();
    }
}
