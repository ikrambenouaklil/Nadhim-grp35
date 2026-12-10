package com.example.myapplication.data.recommendation;

import com.example.myapplication.data.Task;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Summary of the user's tasks and observed routines for context-aware suggestions. */
public final class TaskContextSummary {
    public final int openTaskCount;
    public final int overdueTaskCount;
    public final int completedInLast30Days;
    public final Integer averageCompletedDurationMinutes;
    public final Integer preferredStartHour;
    private final List<Task> openTasks;

    private TaskContextSummary(int openTaskCount, int overdueTaskCount,
                               int completedInLast30Days, Integer averageCompletedDurationMinutes,
                               Integer preferredStartHour, List<Task> openTasks) {
        this.openTaskCount = openTaskCount;
        this.overdueTaskCount = overdueTaskCount;
        this.completedInLast30Days = completedInLast30Days;
        this.averageCompletedDurationMinutes = averageCompletedDurationMinutes;
        this.preferredStartHour = preferredStartHour;
        this.openTasks = openTasks;
    }

    public static TaskContextSummary from(List<Task> tasks) {
        LocalDate today = LocalDate.now();
        long thirtyDaysAgo = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000;
        int open = 0, overdue = 0, completed = 0;
        long durationTotal = 0;
        Map<Integer, Integer> completedHours = new HashMap<>();
        List<Task> openTasks = new ArrayList<>();
        List<Task> safeTasks = tasks == null ? new ArrayList<Task>() : tasks;

        for (Task task : safeTasks) {
            if (task == null) continue;
            if (task.done) {
                if (task.completedAt >= thirtyDaysAgo && task.completedAt > 0) {
                    completed++;
                    durationTotal += Math.max(0, task.duration);
                    int hour = Instant.ofEpochMilli(task.completedAt)
                            .atZone(ZoneId.systemDefault()).getHour();
                    completedHours.put(hour, completedHours.getOrDefault(hour, 0) + 1);
                }
            } else {
                open++;
                openTasks.add(task);
                try {
                    if (LocalDate.parse(task.date).isBefore(today)) overdue++;
                } catch (Exception ignored) { }
            }
        }

        Integer preferredHour = null;
        for (Map.Entry<Integer, Integer> entry : completedHours.entrySet()) {
            if (preferredHour == null || entry.getValue() > completedHours.getOrDefault(preferredHour, 0)) {
                preferredHour = entry.getKey();
            }
        }
        openTasks.sort(Comparator.comparing((Task task) -> task.date == null ? "" : task.date)
                .thenComparingInt(task -> task.minutes));
        Integer averageDuration = completed == 0 ? null : (int) Math.max(15, durationTotal / completed);
        return new TaskContextSummary(open, overdue, completed, averageDuration, preferredHour, openTasks);
    }

    /** JSON that the chat integration can pass as compact user context. */
    public String toJson() {
        JSONObject context = new JSONObject();
        JSONArray upcoming = new JSONArray();
        try {
            context.put("open_task_count", openTaskCount);
            context.put("overdue_task_count", overdueTaskCount);
            context.put("completed_tasks_last_30_days", completedInLast30Days);
            context.put("average_completed_duration_minutes", averageCompletedDurationMinutes == null
                    ? JSONObject.NULL : averageCompletedDurationMinutes);
            context.put("preferred_start_hour", preferredStartHour == null
                    ? JSONObject.NULL : preferredStartHour);
            int limit = Math.min(20, openTasks.size());
            for (int i = 0; i < limit; i++) {
                Task task = openTasks.get(i);
                JSONObject item = new JSONObject();
                item.put("title", task.title);
                item.put("date", task.date);
                item.put("start_minutes", task.minutes);
                item.put("duration_minutes", task.duration);
                item.put("category", task.category);
                item.put("priority", task.priority);
                item.put("deadline", task.deadline == null ? "" : task.deadline);
                upcoming.put(item);
            }
            context.put("upcoming_tasks", upcoming);
        } catch (JSONException ignored) { }
        return context.toString();
    }
}
