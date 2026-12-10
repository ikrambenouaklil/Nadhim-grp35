package com.example.myapplication.notifications;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import com.example.myapplication.R;
import com.example.myapplication.data.SessionManager;
import com.example.myapplication.data.Task;
import com.example.myapplication.data.TaskStore;
import com.example.myapplication.ui.main.MainActivity;

public class TaskReminderReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !TaskReminderScheduler.ACTION_REMIND.equals(intent.getAction())) return;

        String ownerEmail = intent.getStringExtra(TaskReminderScheduler.EXTRA_OWNER_EMAIL);
        long taskId = intent.getLongExtra(TaskReminderScheduler.EXTRA_TASK_ID, -1L);
        if (ownerEmail == null || taskId < 0
                || !ownerEmail.equalsIgnoreCase(SessionManager.getEmail(context))) return;

        Task task = null;
        for (Task candidate : new TaskStore(context).getAll()) {
            if (candidate.id == taskId && !candidate.done) {
                task = candidate;
                break;
            }
        }
        if (task == null || !hasNotificationPermission(context)) return;

        TaskReminderScheduler.ensureChannel(context);
        int notificationId = (int) (task.id ^ (task.id >>> 32));
        if (notificationId == 0) notificationId = 1;
        Intent openApp = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(context, notificationId, openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(context, "task_reminders")
                : new Notification.Builder(context);
        Notification notification = builder
                .setSmallIcon(R.drawable.ic_notification_bell)
                .setContentTitle(context.getString(R.string.task_reminder_title))
                .setContentText(context.getString(R.string.task_reminder_body, task.title))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
                .setContentIntent(contentIntent)
                .build();

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(notificationId, notification);
    }

    private boolean hasNotificationPermission(Context context) {
        return Build.VERSION.SDK_INT < 33
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }
}
