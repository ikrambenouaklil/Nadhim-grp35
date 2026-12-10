package com.example.myapplication.notifications;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.example.myapplication.data.SessionManager;
import com.example.myapplication.data.TaskStore;

/** Restores locally scheduled task reminders after device boot or app update. */
public class ReminderRescheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String email = SessionManager.getEmail(context);
        if (email == null || email.trim().isEmpty()) return;
        TaskReminderScheduler.scheduleAll(context, email, new TaskStore(context).getAll());
    }
}
