package com.example.myapplication.data.recommendation;

import com.example.myapplication.data.Priority;
import com.example.myapplication.data.Task;
import com.example.myapplication.util.DateUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Small, data-driven schedule insights for Today and Calendar. */
public final class ScheduleInsight {
    private ScheduleInsight() { }

    public static Insight forToday(List<Task> tasks) {
        String today = DateUtils.todayKey();
        for (Task task : safe(tasks)) {
            if (task != null && !task.done && task.date != null && task.date.compareTo(today) < 0) {
                return new Insight("Catch up on an overdue task",
                        task.title + " is still unfinished. Reschedule it or finish it before taking on smaller tasks.");
            }
        }
        return forDate(today, tasks);
    }

    public static Insight forDate(String dateKey, List<Task> allTasks) {
        List<Task> tasks = new ArrayList<>();
        for (Task task : safe(allTasks)) {
            if (task != null && !task.done && dateKey.equals(task.date)) tasks.add(task);
        }
        Collections.sort(tasks, Comparator.comparingInt(task -> task.minutes));
        if (tasks.isEmpty()) {
            return new Insight("A clear day to plan intentionally",
                    "No unfinished tasks are scheduled for this day. Keep some flexible time or add your next priority.");
        }

        int totalMinutes = 0;
        for (Task task : tasks) {
            totalMinutes += Math.max(0, task.duration);
        }

        for (int i = 1; i < tasks.size(); i++) {
            Task previous = tasks.get(i - 1);
            Task next = tasks.get(i);
            int gap = next.minutes - (previous.minutes + Math.max(0, previous.duration));
            if (gap >= 30) {
                return new Insight("You have a flexible block",
                        gap + " minutes are free between " + previous.title + " and " + next.title
                                + ". Keep a short buffer or use part of it for a focused task.");
            }
            if (gap < 0) {
                return new Insight("Two tasks overlap",
                        previous.title + " and " + next.title + " overlap by " + (-gap)
                                + " minutes. Move one task to an open time.");
            }
        }

        for (Task task : tasks) {
            if (Priority.fromString(task.priority) == Priority.HIGH) {
                return new Insight("Start with your highest priority",
                        task.title + " is marked high priority at " + DateUtils.formatTime(task.minutes)
                                + ". Protect that focus block first.");
            }
        }

        if (totalMinutes >= 180) {
            return new Insight("Plan a short focus break",
                    "You have " + DateUtils.formatDuration(totalMinutes)
                            + " of unfinished work planned. Leave 15 minutes to recharge between blocks.");
        }
        Task next = tasks.get(0);
        return new Insight("Protect your next focus block",
                next.title + " starts at " + DateUtils.formatTime(next.minutes) + ". Your schedule has "
                        + tasks.size() + (tasks.size() == 1 ? " unfinished task." : " unfinished tasks."));
    }

    private static List<Task> safe(List<Task> tasks) {
        return tasks == null ? Collections.emptyList() : tasks;
    }

    public static final class Insight {
        public final String title;
        public final String body;
        private Insight(String title, String body) { this.title = title; this.body = body; }
    }
}
