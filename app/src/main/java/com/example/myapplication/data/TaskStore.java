package com.example.myapplication.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.example.myapplication.notifications.TaskReminderScheduler;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps all task saving and loading rules in one place.
 * Screens ask this class for tasks instead of accessing storage directly.
 *
 * Tasks are kept in local storage (fast, works offline) AND mirrored to Firestore
 * under users/{uid}/tasks/{taskId}, so you can see every change in the Firebase console.
 */
public class TaskStore {
    private static final String PREFERENCES_NAME = "nadhim_tasks";
    private static final String TASKS_KEY_PREFIX = "tasks_";

    private final SharedPreferences preferences;
    private final String userTasksKey;
    private final Context appContext;

    public TaskStore(Context context) {
        appContext = context.getApplicationContext();
        // Context gives Android the app information needed to open local storage.
        preferences = context.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE
        );

        // Each email gets its own key, keeping user task lists separate.
        String email = SessionManager.getEmail(context);
        String normalizedEmail = AccountStore.normalize(email);
        migrateLegacyTaskKey(preferences, normalizedEmail);
        userTasksKey = normalizedEmail.isEmpty()
                ? null
                : TASKS_KEY_PREFIX + normalizedEmail;
    }

    /** Moves this user's local task list to a new email key without overwriting another list. */
    public static boolean moveTasksToEmail(Context context, String oldEmail, String newEmail) {
        String oldKey = TASKS_KEY_PREFIX + AccountStore.normalize(oldEmail);
        String newKey = TASKS_KEY_PREFIX + AccountStore.normalize(newEmail);
        SharedPreferences tasks = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE);
        migrateLegacyTaskKey(tasks, AccountStore.normalize(oldEmail));
        migrateLegacyTaskKey(tasks, AccountStore.normalize(newEmail));
        if (oldKey.equals(newKey)) return true;
        if (!tasks.contains(oldKey)) return true;
        if (tasks.contains(newKey)) return false;
        return tasks.edit().putString(newKey, tasks.getString(oldKey, "[]"))
                .remove(oldKey).commit();
    }

    /** Keeps task lists created with mixed-case email keys available after normalization. */
    private static void migrateLegacyTaskKey(SharedPreferences tasks, String email) {
        if (email == null || email.isEmpty()) return;
        String normalizedKey = TASKS_KEY_PREFIX + AccountStore.normalize(email);
        if (tasks.contains(normalizedKey)) return;

        for (String storedKey : tasks.getAll().keySet()) {
            if (!storedKey.startsWith(TASKS_KEY_PREFIX)) continue;
            String storedEmail = storedKey.substring(TASKS_KEY_PREFIX.length());
            if (!AccountStore.normalize(storedEmail).equals(AccountStore.normalize(email))) continue;
            tasks.edit().putString(normalizedKey, tasks.getString(storedKey, "[]"))
                    .remove(storedKey).commit();
            return;
        }
    }

    /** Returns the tasks saved for the currently signed-in user. */
    public List<Task> getAll() {
        List<Task> tasks = new ArrayList<>();
        // Without a saved email, do not read or write tasks shared between users.
        if (userTasksKey == null) return tasks;

        String savedJson = preferences.getString(userTasksKey, "[]");

        try {
            JSONArray savedTasks = new JSONArray(savedJson);
            for (int i = 0; i < savedTasks.length(); i++) {
                JSONObject item = savedTasks.getJSONObject(i);
                tasks.add(new Task(
                        item.getLong("id"),
                        item.getString("title"),
                        item.getString("date"),
                        item.getInt("minutes"),
                        item.getInt("duration"),
                        item.optString("notes", ""),
                        item.optString("category", ""),
                        item.optString("priority", ""),
                        item.optBoolean("done", false),
                        item.optLong("completedAt", 0L)
                ));
                tasks.get(tasks.size() - 1).deadline = item.optString("deadline", "");
            }
        } catch (JSONException ignored) {
            // If saved data is damaged, return an empty list instead of crashing the screen.
        }

        return tasks;
    }

    /** Adds one task to the current user list. */
    public boolean add(Task task) {
        List<Task> tasks = getAll();
        tasks.add(task);
        boolean saved = saveAll(tasks);
        if (saved) cloudSave(task);
        return saved;
    }

    /** Saves a planned set of tasks atomically to local storage, then mirrors each to Firestore. */
    public boolean addAll(List<Task> additions) {
        if (userTasksKey == null || additions == null || additions.isEmpty()) return false;
        List<Task> tasks = getAll();
        Set<Long> ids = new HashSet<>();
        for (Task task : tasks) ids.add(task.id);
        for (Task task : additions) {
            if (task == null) return false;
            while (!ids.add(task.id)) task.id++;
            tasks.add(task);
        }
        if (!saveAll(tasks)) return false;
        for (Task task : additions) cloudSave(task);
        return true;
    }
    /** Replaces the saved task with the same id. */
    public boolean update(Task updatedTask) {
        List<Task> tasks = getAll();
        for (int i = 0; i < tasks.size(); i++) {
            if (tasks.get(i).id == updatedTask.id) {
                Task previous = tasks.get(i);
                if (!previous.done && updatedTask.done) {
                    updatedTask.completedAt = System.currentTimeMillis();
                } else if (previous.done && !updatedTask.done) {
                    updatedTask.completedAt = 0L;
                } else if (updatedTask.completedAt == 0L) {
                    updatedTask.completedAt = previous.completedAt;
                }
                tasks.set(i, updatedTask);
                boolean saved = saveAll(tasks);
                if (saved) cloudSave(updatedTask);
                return saved;
            }
        }
        return false;
    }

    /** Removes the task with this id from the user list. */
    public boolean delete(long taskId) {
        List<Task> tasks = getAll();
        boolean removed = false;
        for (int i = tasks.size() - 1; i >= 0; i--) {
            if (tasks.get(i).id == taskId) {
                tasks.remove(i);
                removed = true;
            }
        }
        boolean saved = removed && saveAll(tasks);
        if (saved) cloudDelete(taskId);
        return saved;
    }

    /** Converts tasks to JSON and saves the list under the current user key. */
    private boolean saveAll(List<Task> tasks) {
        if (userTasksKey == null) return false;

        JSONArray array = new JSONArray();
        try {
            for (Task task : tasks) {
                JSONObject item = new JSONObject();
                item.put("id", task.id);
                item.put("title", task.title);
                item.put("date", task.date);
                item.put("minutes", task.minutes);
                item.put("duration", task.duration);
                item.put("notes", task.notes);
                item.put("category", task.category);
                item.put("priority", task.priority);
                item.put("done", task.done);
                item.put("completedAt", task.completedAt);
                item.put("deadline", task.deadline == null ? "" : task.deadline);
                array.put(item);
            }
        } catch (JSONException ignored) {
            return false;
        }

        preferences.edit().putString(userTasksKey, array.toString()).apply();
        TaskReminderScheduler.scheduleAll(appContext, SessionManager.getEmail(appContext), tasks);
        return true;
    }

    // =====================================================================
    // Firestore (cloud copy): users/{uid}/tasks/{taskId}
    // =====================================================================

    /** The signed-in user's cloud task collection, or null when nobody is signed in to Firebase. */
    private static CollectionReference cloudTasks() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return null;
        return FirebaseFirestore.getInstance()
                .collection("users").document(user.getUid()).collection("tasks");
    }

    private static void cloudSave(Task task) {
        CollectionReference cloud = cloudTasks();
        if (cloud == null) return;

        Map<String, Object> data = new HashMap<>();
        data.put("id", task.id);
        data.put("title", task.title);
        data.put("date", task.date);
        data.put("minutes", task.minutes);
        data.put("duration", task.duration);
        data.put("notes", task.notes == null ? "" : task.notes);
        data.put("category", task.category == null ? "" : task.category);
        data.put("priority", task.priority == null ? "" : task.priority);
        data.put("done", task.done);
        data.put("completedAt", task.completedAt);
        data.put("deadline", task.deadline == null ? "" : task.deadline);
        data.put("updatedAt", FieldValue.serverTimestamp());
        // If the phone is offline, Firestore keeps this write and sends it later.
        cloud.document(String.valueOf(task.id)).set(data);
    }

    private static void cloudDelete(long taskId) {
        CollectionReference cloud = cloudTasks();
        if (cloud == null) return;
        cloud.document(String.valueOf(taskId)).delete();
    }

    /**
     * Call right after a successful login (once SessionManager.save has run).
     * Merges cloud tasks with local ones: cloud wins on the same id, and tasks that
     * only exist on the phone are uploaded. Always calls onDone, even on failure.
     */
    public static void syncFromCloud(Context context, Runnable onDone) {
        CollectionReference cloud = cloudTasks();
        if (cloud == null) {
            onDone.run();
            return;
        }
        Context appContext = context.getApplicationContext();

        cloud.get().addOnCompleteListener(result -> {
            try {
                if (result.isSuccessful() && result.getResult() != null) {
                    TaskStore store = new TaskStore(appContext);

                    Map<Long, Task> merged = new LinkedHashMap<>();
                    for (Task local : store.getAll()) merged.put(local.id, local);

                    Set<Long> cloudIds = new HashSet<>();
                    for (DocumentSnapshot doc : result.getResult().getDocuments()) {
                        Long id = doc.getLong("id");
                        String title = doc.getString("title");
                        String date = doc.getString("date");
                        if (id == null || title == null || date == null) continue;

                        Long minutes = doc.getLong("minutes");
                        Long duration = doc.getLong("duration");
                        String notes = doc.getString("notes");
                        String category = doc.getString("category");
                        String priority = doc.getString("priority");

                        merged.put(id, new Task(
                                id, title, date,
                                minutes == null ? 0 : minutes.intValue(),
                                duration == null ? 0 : duration.intValue(),
                                notes == null ? "" : notes,
                                category == null ? "" : category,
                                priority == null ? "" : priority,
                                Boolean.TRUE.equals(doc.getBoolean("done")),
                                doc.getLong("completedAt") == null ? 0L : doc.getLong("completedAt"),
                                doc.getString("deadline") == null ? "" : doc.getString("deadline")));
                        cloudIds.add(id);
                    }

                    List<Task> all = new ArrayList<>(merged.values());
                    store.saveAll(all);
                    for (Task task : all) {
                        if (!cloudIds.contains(task.id)) cloudSave(task);
                    }
                }
            } finally {
                onDone.run();
            }
        });
    }
}
