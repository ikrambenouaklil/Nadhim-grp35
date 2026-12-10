package com.example.myapplication;

import android.app.Application;
import com.example.myapplication.ai.AppCheckInitializer;
import com.google.firebase.FirebaseApp;

public final class NadhimApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        FirebaseApp.initializeApp(this);
        AppCheckInitializer.install();
    }
}
