package com.example.myapplication.ui.auth;
import com.example.myapplication.R;

import android.content.Intent;
import android.os.Bundle;
import android.text.method.HideReturnsTransformationMethod;
import android.text.method.PasswordTransformationMethod;
import android.util.Patterns;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import com.example.myapplication.ui.NadhimActivity;
import com.example.myapplication.ui.theme.ThemeManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;

import android.app.AlertDialog;
import java.util.Locale;

public class RegisterActivity extends NadhimActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // we will work only on this interface
        setContentView(R.layout.activity_register);
        ThemeManager.bindToggle(this);

        FirebaseAuth auth = FirebaseAuth.getInstance();

        EditText name = findViewById(R.id.registerName);
        EditText email = findViewById(R.id.registerEmail);
        EditText password = findViewById(R.id.registerPassword);
        ImageButton passwordVisibility = findViewById(R.id.toggleRegisterPassword);
        passwordVisibility.setOnClickListener(view -> {
            int cursorPosition = password.getSelectionStart();
            boolean hidden = password.getTransformationMethod() instanceof PasswordTransformationMethod;
            if (hidden) {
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

        findViewById(R.id.registerSubmit).setOnClickListener(view -> {
            String userName = name.getText().toString().trim();
            String e = email.getText().toString().trim().toLowerCase(Locale.ROOT);
            String pass = password.getText().toString();

            if (userName.isEmpty() || e.isEmpty() || pass.trim().isEmpty()) {
                Toast.makeText(this, "Complete all fields", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!Patterns.EMAIL_ADDRESS.matcher(e).matches()) {
                Toast.makeText(this, "This email address is not valid", Toast.LENGTH_SHORT).show();
                return;
            }
            if (pass.length() < 6) {
                Toast.makeText(this, "Password must have at least 6 characters", Toast.LENGTH_SHORT).show();
                return;
            }

            view.setEnabled(false); // avoid double taps while Firebase works

            auth.createUserWithEmailAndPassword(e, pass)
                    .addOnSuccessListener(result -> {
                        FirebaseUser user = result.getUser();
                        if (user == null) {
                            view.setEnabled(true);
                            return;
                        }

                        // Keep only the pending Firebase Auth account until the email is verified.
                        user.updateProfile(new UserProfileChangeRequest.Builder()
                                        .setDisplayName(userName).build())
                                .addOnCompleteListener(profileDone ->
                                        user.sendEmailVerification()
                                                .addOnCompleteListener(mailDone -> {
                                                    auth.signOut();
                                                    showVerifyEmail(e, mailDone.isSuccessful());
                                                }));
                    })
                    .addOnFailureListener(ex -> {
                        view.setEnabled(true);
                        Toast.makeText(this, ex.getMessage(), Toast.LENGTH_LONG).show();
                    });
        });

        // if the user clicked on login
        findViewById(R.id.registerLogin).setOnClickListener(view ->
                startActivity(new Intent(this, LoginActivity.class)));
    }

    private void showVerifyEmail(String emailAddress, boolean sent) {
        String message = sent
                ? "We sent a verification link to " + emailAddress
                + ". Open the link, then sign in. Check your spam folder too."
                : "Your account was created, but we could not send the verification email. "
                + "Check your internet connection and try signing in to resend it.";
        new AlertDialog.Builder(this)
                .setTitle("Verify your email")
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    startActivity(new Intent(this, LoginActivity.class));
                    finish();
                })
                .show();
    }

}
