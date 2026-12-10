package com.example.myapplication.ai;

import com.example.myapplication.data.Task;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Validated, non-persistent result returned by the task assistant. */
public final class TaskProposal {
    public enum Intent {
        CREATE_TASK, UPDATE_TASK, COMPLETE_TASK, DELETE_TASK, ASK_QUESTION, OTHER
    }

    private static final Set<String> CATEGORIES =
            new HashSet<>(Arrays.asList("work", "study", "personal", "health", "other"));
    private static final Set<String> PRIORITIES =
            new HashSet<>(Arrays.asList("low", "medium", "high"));

    public final Intent intent;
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
    public final String answer;
    public final String attachmentContext;
    public final double confidence;
    public final boolean needsClarification;
    public final String clarificationQuestion;

    private TaskProposal(Intent intent, String title, String category, String priority,
                         String deadline, String suggestedStart, String requestedStart, String repeatFrequency,
                         String repeatFrom, String repeatUntil, Integer durationMinutes,
                         String reason, String answer, String attachmentContext, double confidence, boolean needsClarification,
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
        this.answer = answer;
        this.attachmentContext = attachmentContext;
        this.confidence = confidence;
        this.needsClarification = needsClarification;
        this.clarificationQuestion = clarificationQuestion;
    }

    public static TaskProposal fromJson(String json) throws JSONException {
        JSONObject object = new JSONObject(json);
        Intent intent;
        try {
            intent = Intent.valueOf(requiredString(object, "intent").toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Unknown task intent", error);
        }

        String title = nullableString(object, "title");
        String category = nullableString(object, "category");
        String priority = nullableString(object, "priority");
        String deadline = nullableString(object, "deadline");
        String suggestedStart = nullableString(object, "suggested_start");
        String requestedStart = nullableString(object, "requested_start");
        String repeatFrequency = nullableString(object, "repeat_frequency");
        if (repeatFrequency == null) repeatFrequency = "none";
        String repeatFrom = nullableString(object, "repeat_from");
        String repeatUntil = nullableString(object, "repeat_until");
        Integer duration = nullableInteger(object, "duration_minutes");
        String reason = nullableString(object, "reason");
        String answer = nullableString(object, "answer");
        String attachmentContext = nullableString(object, "attachment_context");
        double confidence = requiredNumber(object, "confidence");
        boolean needsClarification = requiredBoolean(object, "needs_clarification");
        String clarificationQuestion = nullableString(object, "clarification_question");

        if (title != null && (title.trim().isEmpty() || title.length() > 200)) {
            throw new IllegalArgumentException("Invalid task title");
        }
        if (category != null && !CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Invalid task category");
        }
        if (priority != null && !PRIORITIES.contains(priority)) {
            throw new IllegalArgumentException("Invalid task priority");
        }
        if (deadline != null && !isValidDate(deadline)) {
            throw new IllegalArgumentException("Invalid task deadline");
        }
        if (suggestedStart != null && !isValidLocalDateTime(suggestedStart)) {
            throw new IllegalArgumentException("Invalid suggested start");
        }
        if (!"none".equals(repeatFrequency) && !"daily".equals(repeatFrequency)) {
            throw new IllegalArgumentException("Invalid repeat frequency");
        }
        if (repeatFrom != null && !isValidDate(repeatFrom)) throw new IllegalArgumentException("Invalid repeat start date");
        if (repeatUntil != null && !isValidDate(repeatUntil)) throw new IllegalArgumentException("Invalid repeat end date");
        if ("daily".equals(repeatFrequency) && (repeatFrom == null || repeatUntil == null)) {
            throw new IllegalArgumentException("Daily repeat range is missing");
        }
        if (requestedStart != null && !isValidLocalDateTime(requestedStart)) {
            throw new IllegalArgumentException("Invalid requested start");
        }
        if (duration != null && (duration < 1 || duration > 72 * 60)) {
            throw new IllegalArgumentException("Invalid suggested duration");
        }
        if (!Double.isFinite(confidence) || confidence < 0 || confidence > 1) {
            throw new IllegalArgumentException("Invalid confidence");
        }
        if (needsClarification && (clarificationQuestion == null
                || clarificationQuestion.trim().isEmpty())) {
            throw new IllegalArgumentException("Clarification question is missing");
        }
        if (reason != null && reason.length() > 500) {
            throw new IllegalArgumentException("Recommendation reason is too long");
        }
        if (answer != null && answer.length() > 5000) {
            throw new IllegalArgumentException("Assistant answer is too long");
        }

        if (attachmentContext != null && attachmentContext.length() > 6000) {
            throw new IllegalArgumentException("Attachment context is too long");
        }
        return new TaskProposal(intent, title, category, priority, deadline, suggestedStart, requestedStart,
                repeatFrequency, repeatFrom, repeatUntil, duration, reason, answer, attachmentContext, confidence, needsClarification, clarificationQuestion);
    }

    public Task toConfirmedTask(long id, String editedTitle, String editedCategory,
                                String editedPriority, String editedDeadline,
                                String editedStart, int editedDuration) {
        if (intent != Intent.CREATE_TASK) {
            throw new IllegalStateException("Only create-task proposals can create tasks");
        }
        if (editedTitle == null || editedTitle.trim().isEmpty()) {
            throw new IllegalArgumentException("Task title is required");
        }
        if (editedDeadline != null && !editedDeadline.trim().isEmpty()
                && !isValidDate(editedDeadline.trim())) {
            throw new IllegalArgumentException("Deadline must use YYYY-MM-DD");
        }
        if (!isValidLocalDateTime(editedStart)) {
            throw new IllegalArgumentException("Start must use YYYY-MM-DDTHH:mm");
        }
        if (editedDuration < 1 || editedDuration > 72 * 60) {
            throw new IllegalArgumentException("Duration must be between 1 and 4320 minutes");
        }
        String categoryValue = normalizeOptional(editedCategory);
        String priorityValue = normalizeOptional(editedPriority);
        if (categoryValue != null && !CATEGORIES.contains(categoryValue)) {
            throw new IllegalArgumentException("Choose a supported category");
        }
        if (priorityValue != null && !PRIORITIES.contains(priorityValue)) {
            throw new IllegalArgumentException("Choose a supported priority");
        }

        LocalDateTime start = LocalDateTime.parse(editedStart, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        return new Task(id, editedTitle.trim(), start.toLocalDate().toString(),
                start.getHour() * 60 + start.getMinute(), editedDuration,
                "", categoryValue == null ? "" : categoryValue,
                priorityValue == null ? "" : priorityValue, false,
                normalizeOptional(editedDeadline));
    }

    public static boolean isValidDate(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try {
            return LocalDate.parse(value, DateTimeFormatter.ISO_LOCAL_DATE).toString().equals(value);
        } catch (DateTimeParseException ignored) {
            return false;
        }
    }

    public static boolean isValidLocalDateTime(String value) {
        if (value == null || !value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) return false;
        try {
            return LocalDateTime.parse(value, DateTimeFormatter.ISO_LOCAL_DATE_TIME)
                    .format(DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm", Locale.ROOT))
                    .equals(value);
        } catch (DateTimeParseException ignored) {
            return false;
        }
    }

    private static String normalizeOptional(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String requiredString(JSONObject object, String key) throws JSONException {
        if (!object.has(key) || object.isNull(key)) {
            throw new JSONException("Missing required field: " + key);
        }
        Object value = object.get(key);
        if (!(value instanceof String)) throw new JSONException("Expected string: " + key);
        return (String) value;
    }

    private static String nullableString(JSONObject object, String key) throws JSONException {
        if (!object.has(key)) throw new JSONException("Missing required field: " + key);
        if (object.isNull(key)) return null;
        Object value = object.get(key);
        if (!(value instanceof String)) throw new JSONException("Expected string or null: " + key);
        return (String) value;
    }

    private static Integer nullableInteger(JSONObject object, String key) throws JSONException {
        if (!object.has(key)) throw new JSONException("Missing required field: " + key);
        if (object.isNull(key)) return null;
        Object value = object.get(key);
        if (!(value instanceof Number)) throw new JSONException("Expected integer or null: " + key);
        double number = ((Number) value).doubleValue();
        if (number != Math.rint(number)) throw new JSONException("Expected integer: " + key);
        return ((Number) value).intValue();
    }

    private static double requiredNumber(JSONObject object, String key) throws JSONException {
        if (!object.has(key) || object.isNull(key)) throw new JSONException("Missing number: " + key);
        Object value = object.get(key);
        if (!(value instanceof Number)) throw new JSONException("Expected number: " + key);
        return ((Number) value).doubleValue();
    }

    private static boolean requiredBoolean(JSONObject object, String key) throws JSONException {
        if (!object.has(key) || object.isNull(key)) throw new JSONException("Missing boolean: " + key);
        Object value = object.get(key);
        if (!(value instanceof Boolean)) throw new JSONException("Expected boolean: " + key);
        return (Boolean) value;
    }
}
