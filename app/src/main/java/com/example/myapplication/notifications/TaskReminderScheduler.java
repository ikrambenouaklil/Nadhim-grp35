package com.example.myapplication.notifications;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import com.example.myapplication.R;
import com.example.myapplication.data.Task;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Schedules one on-device reminder at each task's chosen start time. */
public final class TaskReminderScheduler {
    private static final String PREFS = "nadhim_task_reminders";
    private static final String KEY_PREFIX = "scheduled:";
    private static final String CHANNEL_ID = "task_reminders";
    static final String ACTION_REMIND = "com.example.myapplication.action.TASK_REMINDER";
    static final String EXTRA_TASK_ID = "task_id";
    static final String EXTRA_OWNER_EMAIL = "owner_email";

    private TaskReminderScheduler() { }

    public static void ensureChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        android.app.NotificationManager manager = context.getSystemService(android.app.NotificationManager.class);
        if (manager == null || manager.getNotificationChannel(CHANNEL_ID) != null) return;
        android.app.NotificationChannel channel = new android.app.NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.task_reminder_channel_name),
                android.app.NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription(context.getString(R.string.task_reminder_channel_description));
        manager.createNotificationChannel(channel);
    }

    public static void scheduleAll(Context context, String ownerEmail, List<Task> tasks) {
        if (ownerEmail == null || ownerEmail.trim().isEmpty()) return;
        Context app = context.getApplicationContext();
        ensureChannel(app);

        Set<String> previouslyScheduled = new HashSet<>(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_PREFIX + ownerEmail, new HashSet<>()));
        Set<String> scheduledNow = new HashSet<>();
        long now = System.currentTimeMillis();

        for (Task task : tasks) {
            if (task == null || task.done) continue;
            long triggerAt = triggerTime(task);
            if (triggerAt <= now) continue;

            String taskId = String.valueOf(task.id);
            scheduledNow.add(taskId);
            scheduleOne(app, ownerEmail, task.id, triggerAt);
        }

        for (String removedTaskId : previouslyScheduled) {
            if (!scheduledNow.contains(removedTaskId)) {
                cancelOne(app, ownerEmail, removedTaskId);
            }
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putStringSet(KEY_PREFIX + ownerEmail, scheduledNow).apply();
    }

    public static void cancelAll(Context context, String ownerEmail) {
        if (ownerEmail == null || ownerEmail.trim().isEmpty()) return;
        Context app = context.getApplicationContext();
        Set<String> scheduled = new HashSet<>(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_PREFIX + ownerEmail, new HashSet<>()));
        for (String taskId : scheduled) cancelOne(app, ownerEmail, taskId);
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_PREFIX + ownerEmail).apply();
    }

    static long triggerTime(Task task) {
        try {
            int safeMinutes = Math.max(0, Math.min(task.minutes, 23 * 60 + 59));
            LocalDate date = LocalDate.parse(task.date);
            LocalDateTime start = LocalDateTime.of(date,
                    LocalTime.of(safeMinutes / 60, safeMinutes % 60));
            return start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static void scheduleOne(Context context, String email, long taskId, long triggerAt) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent pendingIntent = pendingIntent(context, email, String.valueOf(taskId));
        if (manager == null || pendingIntent == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !manager.canScheduleExactAlarms()) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
        } else {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent);
        }
    }

    private static void cancelOne(Context context, String email, String taskId) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent pendingIntent = pendingIntent(context, email, taskId);
        if (manager != null && pendingIntent != null) manager.cancel(pendingIntent);
        if (pendingIntent != null) pendingIntent.cancel();
    }

    private static PendingIntent pendingIntent(Context context, String email, String taskId) {
        Intent intent = new Intent(context, TaskReminderReceiver.class)
                .setAction(ACTION_REMIND)
                .setData(Uri.parse("nadhim://reminder/" + Uri.encode(email) + "/" + taskId))
                .putExtra(EXTRA_TASK_ID, Long.parseLong(taskId))
                .putExtra(EXTRA_OWNER_EMAIL, email);
        int requestCode = (email + ":" + taskId).hashCode();
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
