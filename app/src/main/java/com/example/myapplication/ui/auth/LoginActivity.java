package com.example.myapplication.ui.auth;

import com.example.myapplication.R;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.Patterns;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialException;

import com.example.myapplication.data.SessionManager;
import com.example.myapplication.data.TaskStore;
import com.example.myapplication.ui.NadhimActivity;
import com.example.myapplication.ui.main.MainActivity;
import com.example.myapplication.ui.theme.ThemeManager;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Date;

public class LoginActivity extends NadhimActivity {

    private static final long UNVERIFIED_ACCOUNT_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000;
    private FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // use the login interface
        setContentView(R.layout.activity_login);
        ThemeManager.bindToggle(this);

        auth = FirebaseAuth.getInstance();

        EditText email = findViewById(R.id.loginEmail);
        EditText password = findViewById(R.id.loginPassword);

        // eye button
        ImageButton passwordVisibility = findViewById(R.id.togglePasswordVisibility);
        passwordVisibility.setOnClickListener(view -> {
            int cursorPosition = password.getSelectionStart();
            boolean isHidden = password.getTransformationMethod() instanceof PasswordTransformationMethod;
            if (isHidden) {
                password.setTransformationMethod(HideReturnsTransformationMethod.getInstance());
                passwordVisibility.setImageResource(R.drawable.ic_visibility);
                passwordVisibility.setContentDescription(getString(R.string.hide_password));
            } else {
                password.setTransformationMethod(PasswordTransformationMethod.getInstance());
                passwordVisibility.setImageResource(R.drawable.ic_visibility_off);
                passwordVisibility.setContentDescription(getString(R.string.show_password));
            }
            password.setSelection(Math.max(cursorPosition, 0));
        });

        // Forgot password: Firebase sends a reset link to the typed email.
        findViewById(R.id.forgotPassword).setOnClickListener(view -> {
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (e.isEmpty()) {
                Toast.makeText(this, "Type your email above first", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                Toast.makeText(this, "Enter a valid email address", Toast.LENGTH_SHORT).show();
                return;
            }
            auth.sendPasswordResetEmail(e)
                    .addOnSuccessListener(unused -> Toast.makeText(this,
                            "If this email has an account, a reset link was sent",
                            Toast.LENGTH_LONG).show())
                    .addOnFailureListener(ex -> Toast.makeText(this,
                            resetEmailError(ex), Toast.LENGTH_LONG).show());
        });

        // once the user clicks on submit
        findViewById(R.id.loginSubmit).setOnClickListener(view -> {
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            String pass = password.getText().toString();

            if (e.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, "Enter your email and password", Toast.LENGTH_SHORT).show();
                return;
            }

            auth.signInWithEmailAndPassword(e, pass)
                    .addOnSuccessListener(result -> {
                        FirebaseUser user = result.getUser();
                        if (user == null) return;
                        if (!user.isEmailVerified()) {
                            long createdAt = user.getMetadata() == null
                                    ? 0L : user.getMetadata().getCreationTimestamp();
                            if (createdAt > 0L
                                    && System.currentTimeMillis() - createdAt >= UNVERIFIED_ACCOUNT_MAX_AGE_MS) {
                                deleteExpiredUnverifiedAccount(user);
                                return;
                            }
                            showVerificationRequired(user);
                            return;
                        }
                        finishLogin(user, e);
                    })
                    .addOnFailureListener(ex -> Toast.makeText(this,
                            "Email or password is incorrect", Toast.LENGTH_SHORT).show());
        });

        findViewById(R.id.loginGoogle).setOnClickListener(view -> signInWithGoogle());

        findViewById(R.id.loginSignUp).setOnClickListener(view ->
                startActivity(new Intent(this, RegisterActivity.class)));
    }

    private void deleteExpiredUnverifiedAccount(FirebaseUser user) {
        user.delete().addOnCompleteListener(task -> {
            auth.signOut();
            Toast.makeText(this, task.isSuccessful()
                            ? "This account was not verified within 30 days and has been removed. Register again with an email you can access."
                            : "This unverified account has expired. Please try again or register a new account.",
                    Toast.LENGTH_LONG).show();
        });
    }

    private String resetEmailError(Exception error) {
        if (error instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) error).getErrorCode();
            if ("ERROR_INVALID_EMAIL".equals(code)) return "Enter a valid email address";
            if ("ERROR_TOO_MANY_REQUESTS".equals(code)) {
                return "Too many attempts. Please try again later";
            }
            if ("ERROR_NETWORK_REQUEST_FAILED".equals(code)) {
                return "Network error. Check your internet connection and try again";
            }
        }
        return "Could not send the reset email. Check your connection and Firebase Email/Password settings";
    }

    private void showVerificationRequired(FirebaseUser user) {
        new AlertDialog.Builder(this)
                .setTitle("Verify your email")
                .setMessage("Open the verification link sent to " + user.getEmail()
                        + " before signing in. If you cannot find it, we can send it again.")
                .setPositiveButton("Resend link", (dialog, which) ->
                        user.sendEmailVerification().addOnCompleteListener(task -> {
                            auth.signOut();
                            Toast.makeText(this, task.isSuccessful()
                                            ? "Verification link sent. Check your inbox and spam folder."
                                            : "Could not send the link. Check your connection and try again.",
                                    Toast.LENGTH_LONG).show();
                        }))
                .setNegativeButton(android.R.string.ok, (dialog, which) -> auth.signOut())
                .setOnCancelListener(dialog -> auth.signOut())
                .show();
    }

    /** Saves the session, records the login in Firestore, loads the user's tasks, opens the app. */
    private void finishLogin(FirebaseUser user, String emailFallback) {
        String displayName = user.getDisplayName();
        String userName = displayName == null ? "" : displayName;
        String mail = user.getEmail() == null
                ? emailFallback
                : user.getEmail().toLowerCase(Locale.ROOT);

        Map<String, Object> data = new HashMap<>();
        data.put("lastLoginAt", FieldValue.serverTimestamp());
        data.put("name", userName);
        data.put("email", mail);
        data.put("createdAt", new Date(user.getMetadata().getCreationTimestamp()));
        data.put("provider", isGoogleAccount(user) ? "google" : "password");
        FirebaseFirestore.getInstance().collection("users")
                .document(user.getUid()).set(data, SetOptions.merge());

        SessionManager.save(this, userName, mail);

        // Download this user's tasks from the cloud first, then open the app.
        TaskStore.syncFromCloud(this, () -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });
    }

    private boolean isGoogleAccount(FirebaseUser user) {
        return user.getProviderData().stream()
                .anyMatch(profile -> "google.com".equals(profile.getProviderId()));
    }

    // =====================================================================
    // Google sign-in (Credential Manager + Firebase)
    // =====================================================================

    private void signInWithGoogle() {
        GetGoogleIdOption option = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                // generated automatically by google-services.json once Google sign-in is enabled
                .setServerClientId(getString(R.string.default_web_client_id))
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build();

        CredentialManager.create(this).getCredentialAsync(
                this,
                request,
                null,
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<>() {
                    @Override
                    public void onResult(@NonNull GetCredentialResponse response) {
                        handleGoogleCredential(response.getCredential());
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException ex) {
                        Toast.makeText(LoginActivity.this,
                                "Google sign-in failed: " + ex.getMessage(),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void handleGoogleCredential(Credential credential) {
        if (!(credential instanceof CustomCredential)
                || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                .equals(credential.getType())) {
            Toast.makeText(this, "Unsupported Google credential", Toast.LENGTH_LONG).show();
            return;
        }

        try {
            GoogleIdTokenCredential google =
                    GoogleIdTokenCredential.createFrom(credential.getData());
            AuthCredential firebaseCredential =
                    GoogleAuthProvider.getCredential(google.getIdToken(), null);

            auth.signInWithCredential(firebaseCredential)
                    .addOnSuccessListener(result -> {
                        FirebaseUser user = result.getUser();
                        if (user == null) return;
                        finishLogin(user, "");
                    })
                    .addOnFailureListener(ex -> Toast.makeText(this,
                            "Firebase rejected the Google account: " + ex.getMessage(),
                            Toast.LENGTH_LONG).show());
        } catch (Exception ex) {
            Toast.makeText(this, "Invalid Google response", Toast.LENGTH_LONG).show();
        }
    }
}
