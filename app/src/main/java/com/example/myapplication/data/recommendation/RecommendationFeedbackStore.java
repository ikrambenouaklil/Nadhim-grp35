package com.example.myapplication.data.recommendation;

import android.content.Context;
import android.content.SharedPreferences;

import com.example.myapplication.data.AccountStore;
import com.example.myapplication.data.Task;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Keeps accept/edit/reject feedback locally so future recommendations can learn from it. */
public final class RecommendationFeedbackStore {
    public static final String ACCEPTED = "accepted";
    public static final String EDITED = "edited";
    public static final String REJECTED = "rejected";
    private static final String PREFS = "nadhim_recommendation_feedback";
    private static final int MAX_RECORDS = 200;

    private RecommendationFeedbackStore() { }

    public static void record(Context context, String email, TaskProposal proposal,
                              String action, Task finalTask) {
        if (email == null || email.trim().isEmpty() || proposal == null) return;
        if (!ACCEPTED.equals(action) && !EDITED.equals(action) && !REJECTED.equals(action)) return;

        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String key = AccountStore.normalize(email);
        JSONArray records;
        try { records = new JSONArray(preferences.getString(key, "[]")); }
        catch (JSONException ignored) { records = new JSONArray(); }

        JSONObject record = new JSONObject();
        try {
            record.put("recorded_at", System.currentTimeMillis());
            record.put("action", action);
            record.put("confidence", proposal.confidence);
            record.put("suggested_start", proposal.suggestedStart);
            record.put("suggested_priority", proposal.priority);
            if (finalTask != null) {
                record.put("final_date", finalTask.date);
                record.put("final_start_minutes", finalTask.minutes);
                record.put("final_priority", finalTask.priority);
            }
            records.put(record);
        } catch (JSONException ignored) { return; }

        JSONArray recent = new JSONArray();
        int first = Math.max(0, records.length() - MAX_RECORDS);
        for (int i = first; i < records.length(); i++) recent.put(records.opt(i));
        preferences.edit().putString(key, recent.toString()).apply();
    }

    public static String getRecentJson(Context context, String email) {
        if (email == null || email.trim().isEmpty()) return "[]";
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(AccountStore.normalize(email), "[]");
    }
}
