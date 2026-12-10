package com.example.myapplication.data;

import java.io.Serializable;

/** Data for one scheduled task. */
public class Task implements Serializable {
    private static final long serialVersionUID = 1L;

    public long id;
    public String title;
    public String date;
    public int minutes;
    public int duration;
    public String notes;
    public String category;
    public String priority;
    public boolean done;
    /** Unix milliseconds when the user completed the task; zero if unfinished/unknown. */
    public long completedAt;
    /** Optional explicit due date, separate from the scheduled task start. */
    public String deadline;

    public Task(long id, String title, String date, int minutes, int duration,
                String notes, String category, String priority, boolean done) {
        this(id, title, date, minutes, duration, notes, category, priority, done, 0L);
    }

    public Task(long id, String title, String date, int minutes, int duration,
                String notes, String category, String priority, boolean done, String deadline) {
        this(id, title, date, minutes, duration, notes, category, priority, done, 0L);
        this.deadline = deadline == null ? "" : deadline;
    }

    public Task(long id, String title, String date, int minutes, int duration,
                String notes, String category, String priority, boolean done, long completedAt) {
        this(id, title, date, minutes, duration, notes, category, priority, done, completedAt, "");
    }

    public Task(long id, String title, String date, int minutes, int duration,
                String notes, String category, String priority, boolean done,
                long completedAt, String deadline) {
        this.id = id;
        this.title = title;
        this.date = date;
        this.minutes = minutes;
        this.duration = duration;
        this.notes = notes;
        this.category = category;
        this.priority = priority;
        this.done = done;
        this.completedAt = completedAt;
        this.deadline = deadline == null ? "" : deadline;
    }
}
