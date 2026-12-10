package com.example.myapplication.data.recommendation;

import com.example.myapplication.data.Task;

import org.json.JSONException;
import org.json.JSONObject;

/** The stable JSON contract between Gemini and the Android task planner. */
public final class TaskProposal {
    public final String intent;
    public final String title;
    public final String category;
    public final String priority;
    public final String deadline;
    public final String suggestedStart;
    public final String requestedStart;
    public final String repeatFrequency;
    public final String repeatFrom;
    public final String repeatUntil;
    public final Integer durationMinutes;
    public final String reason;
    public final double confidence;
    public final boolean needsClarification;
    public final String clarificationQuestion;

    private TaskProposal(String intent, String title, String category, String priority,
                         String deadline, String suggestedStart, String requestedStart, String repeatFrequency,
                         String repeatFrom, String repeatUntil, Integer durationMinutes,
                         String reason, double confidence, boolean needsClarification,
                         String clarificationQuestion) {
        this.intent = intent;
        this.title = title;
        this.category = category;
        this.priority = priority;
        this.deadline = deadline;
        this.suggestedStart = suggestedStart;
        this.requestedStart = requestedStart;
        this.repeatFrequency = repeatFrequency;
        this.repeatFrom = repeatFrom;
        this.repeatUntil = repeatUntil;
        this.durationMinutes = durationMinutes;
        this.reason = reason;
        this.confidence = confidence;
        this.needsClarification = needsClarification;
        this.clarificationQuestion = clarificationQuestion;
    }

    public static TaskProposal fromGeminiJson(String response) throws JSONException {
        if (response == null || response.trim().isEmpty()) {
            throw new JSONException("Gemini returned an empty response");
        }
        String json = response.trim();
        if (json.startsWith("```")) {
            json = json.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "").trim();
        }
        JSONObject object = new JSONObject(json);
        Integer duration = null;
        if (!object.isNull("duration_minutes") && object.has("duration_minutes")) {
            duration = Math.max(15, Math.min(720, object.optInt("duration_minutes", 30)));
        }
        double confidence = Math.max(0.0, Math.min(1.0, object.optDouble("confidence", 0.5)));
        return new TaskProposal(
                value(object, "intent", "other"), nullableValue(object, "title"),
                nullableValue(object, "category"), nullableValue(object, "priority"),
                nullableValue(object, "deadline"), nullableValue(object, "suggested_start"),
                nullableValue(object, "requested_start"),
                nullableValue(object, "repeat_frequency"), nullableValue(object, "repeat_from"),
                nullableValue(object, "repeat_until"), duration, nullableValue(object, "reason"), confidence,
                object.optBoolean("needs_clarification", false),
                nullableValue(object, "clarification_question"));
    }

    public static TaskProposal forManualTask(Task task, int suggestedDuration, String reason) {
        String requestedStart = task.date + "T" + String.format(java.util.Locale.ROOT, "%02d:%02d",
                task.minutes / 60, task.minutes % 60);
        return new TaskProposal("create_task", task.title, task.category, task.priority,
                task.deadline, requestedStart, requestedStart, "none", null, null, suggestedDuration,
                reason, 0.9, false, null);
    }

    public static TaskProposal forManualTask(Task task,
            com.example.myapplication.ai.TaskProposal modelProposal) {
        String requestedStart = task.date + "T" + String.format(java.util.Locale.ROOT, "%02d:%02d",
                task.minutes / 60, task.minutes % 60);
        String start = modelProposal == null || modelProposal.suggestedStart == null
                ? requestedStart : modelProposal.suggestedStart;
        return new TaskProposal("create_task", task.title,
                modelProposal == null || modelProposal.category == null ? task.category : modelProposal.category,
                modelProposal == null || modelProposal.priority == null ? task.priority : modelProposal.priority,
                task.deadline, start, requestedStart, "none", null, null,
                modelProposal == null || modelProposal.durationMinutes == null
                        ? task.duration : modelProposal.durationMinutes,
                modelProposal == null ? "" : modelProposal.reason,
                modelProposal == null ? 0.9 : modelProposal.confidence,
                false, null);
    }

    private static String value(JSONObject object, String key, String fallback) {
        String result = object.optString(key, fallback);
        return result == null || result.trim().isEmpty() ? fallback : result.trim();
    }

    private static String nullableValue(JSONObject object, String key) {
        if (!object.has(key) || object.isNull(key)) return null;
        String result = object.optString(key, "").trim();
        return result.isEmpty() || "null".equalsIgnoreCase(result) ? null : result;
    }
}
