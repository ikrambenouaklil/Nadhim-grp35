package com.example.myapplication.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.example.myapplication.R;
import com.example.myapplication.data.Task;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Editable preview; the task reaches storage only after explicit confirmation. */
public final class TaskProposalDialog {
    public interface OnConfirm { void onConfirm(Task task); }
    private static final String NOT_SET = "Not set";
    private TaskProposalDialog() { }

    public static void show(Activity activity, Task suggestion, String deadline,
                            String reason, double confidence, OnConfirm onConfirm) {
        View form = activity.getLayoutInflater().inflate(R.layout.dialog_ai_task_proposal, null);
        EditText title = form.findViewById(R.id.aiProposalTitle);
        Spinner category = form.findViewById(R.id.aiProposalCategory);
        Spinner priority = form.findViewById(R.id.aiProposalPriority);
        EditText due = form.findViewById(R.id.aiProposalDeadline);
        EditText start = form.findViewById(R.id.aiProposalStart);
        EditText duration = form.findViewById(R.id.aiProposalDuration);
        TextView reasonView = form.findViewById(R.id.aiProposalReason);
        TextView confidenceView = form.findViewById(R.id.aiProposalConfidence);
        TextView scheduleSummary = form.findViewById(R.id.aiProposalScheduleSummary);

        title.setText(suggestion.title == null ? "" : suggestion.title);
        due.setText(deadline == null ? "" : deadline);
        String initialStartValue = suggestion.date + "T" + com.example.myapplication.util.DateUtils.formatTime(suggestion.minutes);
        start.setText(initialStartValue);
        String readableStart;
        try {
            readableStart = LocalDateTime.parse(initialStartValue).format(DateTimeFormatter.ofPattern(
                    "EEEE, d MMMM yyyy 'at' HH:mm", Locale.getDefault()));
        } catch (DateTimeParseException ignored) {
            readableStart = initialStartValue;
        }
        scheduleSummary.setText("Proposed schedule\n" + readableStart
                + (reason == null || reason.trim().isEmpty() ? "" : "\n" + reason));
        duration.setText(String.valueOf(suggestion.duration));
        reasonView.setText(reason == null || reason.trim().isEmpty() ? "" : "Recommendation: " + reason);
        reasonView.setVisibility(reason == null || reason.trim().isEmpty() ? View.GONE : View.VISIBLE);
        confidenceView.setText(String.format(Locale.ROOT, "AI confidence: %d%%", Math.round(confidence * 100)));
        setOptions(activity, category, Arrays.asList(NOT_SET, "work", "study", "personal", "health", "other"), suggestion.category);
        setOptions(activity, priority, Arrays.asList(NOT_SET, "low", "medium", "high"), suggestion.priority);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Review task suggestion")
                .setView(form)
                .setPositiveButton("Confirm and add", null)
                .setNegativeButton("Cancel", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String name = title.getText().toString().trim();
                String deadlineValue = due.getText().toString().trim();
                String startValue = start.getText().toString().trim();
                int minutes = Integer.parseInt(duration.getText().toString().trim());
                if (name.isEmpty()) throw new IllegalArgumentException("Enter a task title.");
                if (!deadlineValue.isEmpty() && !TaskProposal.isValidDate(deadlineValue))
                    throw new IllegalArgumentException("Deadline must use YYYY-MM-DD.");
                if (!TaskProposal.isValidLocalDateTime(startValue))
                    throw new IllegalArgumentException("Start must use YYYY-MM-DDTHH:mm.");
                if (minutes < 15 || minutes > 720)
                    throw new IllegalArgumentException("Duration must be between 15 and 720 minutes.");
                LocalDateTime parsed = LocalDateTime.parse(startValue);
                Task confirmed = new Task(suggestion.id, name, parsed.toLocalDate().toString(),
                        parsed.getHour() * 60 + parsed.getMinute(), minutes, suggestion.notes,
                        selectedValue(category), selectedValue(priority), false, deadlineValue);
                onConfirm.onConfirm(confirmed);
                dialog.dismiss();
            } catch (NumberFormatException | DateTimeParseException error) {
                Toast.makeText(activity, "Check the date, time, and duration fields.", Toast.LENGTH_LONG).show();
            } catch (IllegalArgumentException error) {
                Toast.makeText(activity, error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }));
        dialog.show();
    }

    private static void setOptions(Activity activity, Spinner spinner, List<String> options, String selected) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        int index = options.indexOf(selected == null || selected.trim().isEmpty()
                ? NOT_SET : selected.toLowerCase(Locale.ROOT));
        spinner.setSelection(Math.max(0, index));
    }

    private static String selectedValue(Spinner spinner) {
        String value = String.valueOf(spinner.getSelectedItem());
        return NOT_SET.equals(value) ? "" : value;
    }
}
