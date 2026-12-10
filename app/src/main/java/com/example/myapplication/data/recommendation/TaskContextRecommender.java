package com.example.myapplication.data.recommendation;

import com.example.myapplication.data.Priority;
import com.example.myapplication.data.Task;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Validates Gemini's proposal against the user's schedule and completion habits. */
public final class TaskContextRecommender {
    private static final int SLOT_STEP_MINUTES = 15;
    private static final int SEARCH_LIMIT_DAYS = 90;

    private TaskContextRecommender() { }

    public static Recommendation recommend(TaskProposal proposal, List<Task> existingTasks) {
        List<Task> tasks = existingTasks == null ? new ArrayList<>() : existingTasks;
        if (proposal == null || !"create_task".equalsIgnoreCase(proposal.intent)) {
            return Recommendation.notActionable("This response does not request a new task.");
        }
        if (proposal.needsClarification) {
            return Recommendation.needsClarification(proposal.clarificationQuestion,
                    proposal.reason, proposal.confidence);
        }
        if (proposal.title == null || proposal.title.trim().isEmpty()) {
            return Recommendation.needsClarification("What task would you like me to add?",
                    proposal.reason, proposal.confidence);
        }

        LocalDate deadline = parseDate(proposal.deadline);
        LocalDateTime modelTime = parseStart(proposal.suggestedStart);
        LocalDateTime requestedTime = parseStart(proposal.requestedStart);
        LocalDateTime targetTime = modelTime == null ? requestedTime : modelTime;
        if (deadline == null && targetTime == null) {
            return Recommendation.needsClarification(
                    "When would you like to schedule this task?", proposal.reason, proposal.confidence);
        }

        TaskContextSummary context = TaskContextSummary.from(tasks);
        int duration = proposal.durationMinutes == null
                ? (context.averageCompletedDurationMinutes == null ? 30 : context.averageCompletedDurationMinutes)
                : proposal.durationMinutes;
        duration = Math.max(15, Math.min(720, duration));

        LocalDate today = LocalDate.now();
        // Preserve an explicitly requested time that is only a few minutes ahead.
        LocalDateTime now = LocalDateTime.now().plusMinutes(1);
        LocalDateTime duplicateTime = requestedTime == null ? targetTime : requestedTime;
        if (duplicateTime != null) {
            String normalizedTitle = proposal.title.trim();
            for (Task existing : tasks) {
                if (existing == null || existing.title == null || existing.date == null) continue;
                int existingMinutes = Math.max(0, Math.min(1439, existing.minutes));
                if (normalizedTitle.equalsIgnoreCase(existing.title.trim())
                        && duplicateTime.toLocalDate().toString().equals(existing.date)
                        && duplicateTime.getHour() * 60 + duplicateTime.getMinute() == existingMinutes) {
                    String when = duplicateTime.toLocalDate() + " at "
                            + String.format(java.util.Locale.ROOT, "%02d:%02d",
                            duplicateTime.getHour(), duplicateTime.getMinute());
                    return Recommendation.needsClarification(
                            "You already have \"" + existing.title + "\" scheduled for " + when
                                    + ". Do you want to add it again or choose another time?",
                            proposal.reason, proposal.confidence);
                }
            }
        }
        if (deadline != null && deadline.isBefore(today)) {
            return Recommendation.needsClarification(
                    "This deadline has passed. Should I choose a new date?", proposal.reason, proposal.confidence);
        }
        LocalDateTime lastStart = deadline != null
                ? deadline.atTime(23, 59).minusMinutes(duration)
                : targetTime.toLocalDate().atTime(23, 59).minusMinutes(duration);
        LocalDateTime searchEnd = min(lastStart, now.plusDays(SEARCH_LIMIT_DAYS));

        LocalDateTime selected = null;
        if (targetTime != null && !targetTime.isBefore(now) && !targetTime.isAfter(searchEnd)
                && fits(targetTime, duration, tasks, deadline)) {
            selected = targetTime;
        } else {
            selected = findBestSlot(now, searchEnd, duration, targetTime,
                    context.preferredStartHour == null ? 17 : context.preferredStartHour,
                    tasks, deadline);
        }
        if (selected == null) {
            return Recommendation.needsClarification(
                    "I couldn't find a free time before the deadline. Should I move the deadline?",
                    proposal.reason, proposal.confidence);
        }

        Priority priority = Priority.fromString(proposal.priority);
        if (priority == Priority.NONE) priority = inferPriority(deadline, today);
        String category = proposal.category == null || proposal.category.trim().isEmpty()
                ? inferCategory(proposal.title) : proposal.category.trim();
        boolean moved = (targetTime != null && !selected.equals(targetTime))
                || (requestedTime != null && !selected.equals(requestedTime));
        String reason = proposal.reason == null ? "" : proposal.reason.trim();
        if (moved) {
            String explanation = adjustmentReason(targetTime, requestedTime, duration, tasks, now, selected);
            reason = reason.isEmpty() ? explanation : reason + " " + explanation;
        }

        Task task = new Task(System.currentTimeMillis(), proposal.title.trim(),
                selected.toLocalDate().toString(), selected.getHour() * 60 + selected.getMinute(),
                duration, "", category, priority.storageValue(), false);
        double confidence = moved ? Math.max(0.35, proposal.confidence - 0.12) : proposal.confidence;
        return Recommendation.ready(task, reason, confidence, moved);
    }

    /** Builds one occurrence per date for an explicitly requested daily repeat. */
    public static BatchRecommendation recommendDailyBatch(TaskProposal proposal, List<Task> existingTasks) {
        List<Task> tasks = existingTasks == null ? new ArrayList<>() : existingTasks;
        if (proposal == null || !"daily".equalsIgnoreCase(proposal.repeatFrequency)) {
            return BatchRecommendation.failure("This is not a daily task plan.");
        }
        if (proposal.title == null || proposal.title.trim().isEmpty()) {
            return BatchRecommendation.failure("I need the task name before I can build the daily plan.");
        }
        LocalDate from = parseDate(proposal.repeatFrom);
        LocalDate until = parseDate(proposal.repeatUntil);
        if (from == null || until == null || until.isBefore(from)) {
            return BatchRecommendation.failure("I couldn't understand the start and end dates for this daily plan.");
        }
        LocalDate today = LocalDate.now();
        if (from.isBefore(today) || until.isBefore(today)) {
            return BatchRecommendation.failure("A daily plan cannot be created for dates that have already passed.");
        }
        long dayCount = java.time.temporal.ChronoUnit.DAYS.between(from, until) + 1;
        if (dayCount > 31) {
            return BatchRecommendation.failure("Daily plans can cover up to 31 days at a time. Please choose a shorter range.");
        }

        TaskContextSummary context = TaskContextSummary.from(tasks);
        int duration = proposal.durationMinutes == null
                ? (context.averageCompletedDurationMinutes == null ? 30 : context.averageCompletedDurationMinutes)
                : proposal.durationMinutes;
        duration = Math.max(15, Math.min(720, duration));
        LocalDateTime requested = parseStart(proposal.requestedStart);
        if (requested == null) requested = parseStart(proposal.suggestedStart);
        int preferredMinutes = requested == null
                ? (context.preferredStartHour == null ? 17 : context.preferredStartHour) * 60
                : requested.getHour() * 60 + requested.getMinute();
        LocalDateTime now = LocalDateTime.now().plusMinutes(1);

        Priority priority = Priority.fromString(proposal.priority);
        if (priority == Priority.NONE) priority = Priority.MEDIUM;
        String category = proposal.category == null || proposal.category.trim().isEmpty()
                ? inferCategory(proposal.title) : proposal.category.trim();
        List<Task> planned = new ArrayList<>();
        List<Task> simulated = new ArrayList<>(tasks);
        int alreadyScheduled = 0;

        for (LocalDate date = from; !date.isAfter(until); date = date.plusDays(1)) {
            boolean exists = false;
            for (Task task : simulated) {
                if (task != null && task.title != null && task.date != null
                        && task.title.trim().equalsIgnoreCase(proposal.title.trim())
                        && date.toString().equals(task.date)) {
                    exists = true;
                    break;
                }
            }
            if (exists) {
                alreadyScheduled++;
                continue;
            }

            LocalDateTime dayStart = date.atStartOfDay();
            if (date.equals(today) && now.isAfter(dayStart)) dayStart = roundUp(now, SLOT_STEP_MINUTES);
            LocalDateTime dayEnd = date.atTime(23, 59).minusMinutes(duration);
            LocalDateTime selected = null;
            long bestDistance = Long.MAX_VALUE;
            for (LocalDateTime cursor = roundUp(dayStart, SLOT_STEP_MINUTES);
                 !cursor.isAfter(dayEnd); cursor = cursor.plusMinutes(SLOT_STEP_MINUTES)) {
                if (!fits(cursor, duration, simulated, null)) continue;
                long distance = Math.abs(cursor.getHour() * 60L + cursor.getMinute() - preferredMinutes);
                if (distance < bestDistance) {
                    selected = cursor;
                    bestDistance = distance;
                    if (distance == 0) break;
                }
            }
            if (selected == null) {
                return BatchRecommendation.failure("No free slot was found for this task on " + date
                        + ". Nothing was saved; change the duration or date range and try again.");
            }
            Task item = new Task(System.currentTimeMillis() + planned.size(), proposal.title.trim(),
                    date.toString(), selected.getHour() * 60 + selected.getMinute(), duration,
                    "", category, priority.storageValue(), false);
            planned.add(item);
            simulated.add(item);
        }
        return BatchRecommendation.success(planned, alreadyScheduled);
    }
    private static String adjustmentReason(LocalDateTime target, LocalDateTime requested,
                                           int duration, List<Task> tasks, LocalDateTime now,
                                           LocalDateTime selected) {
        String selectedTime = selected.toLocalDate() + " at "
                + String.format(java.util.Locale.ROOT, "%02d:%02d", selected.getHour(), selected.getMinute());
        LocalDateTime conflictTime = requested == null ? target : requested;
        String conflictingTitle = null;
        if (conflictTime != null && !fits(conflictTime, duration, tasks, null)) {
            for (Task task : tasks) {
                if (task == null || task.done || task.date == null) continue;
                LocalDate taskDate = parseDate(task.date);
                if (taskDate == null) continue;
                LocalDateTime busyStart = taskDate.atStartOfDay()
                        .plusMinutes(Math.max(0, Math.min(1439, task.minutes)));
                LocalDateTime busyEnd = busyStart.plusMinutes(Math.max(0, task.duration));
                if (conflictTime.isBefore(busyEnd) && conflictTime.plusMinutes(duration).isAfter(busyStart)) {
                    conflictingTitle = task.title == null || task.title.trim().isEmpty()
                            ? "another task" : task.title;
                    break;
                }
            }
        }
        if (conflictingTitle != null) {
            String prefix = requested != null && requested.isBefore(now)
                    ? "The requested time has passed and overlaps "
                    : "Your requested time overlaps ";
            return prefix + conflictingTitle + ", so I suggest " + selectedTime + ".";
        }
        if (requested != null && requested.isBefore(now)) {
            return "The requested time has already passed, so the next available slot is " + selectedTime + ".";
        }
        if (requested != null && target != null && !requested.equals(target)) {
            return "The suggested time differs from the time you requested. Review it before adding the task.";
        }
        return "I couldn't use the requested time, so I suggest the next available slot: " + selectedTime + ".";
    }

    private static LocalDate parseDate(String value) {
        if (value == null) return null;
        try { return LocalDate.parse(value); } catch (DateTimeParseException ignored) { return null; }
    }

    private static LocalDateTime parseStart(String value) {
        if (value == null) return null;
        try { return LocalDateTime.parse(value); } catch (DateTimeParseException ignored) { }
        try {
            return OffsetDateTime.parse(value).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        } catch (DateTimeParseException ignored) { return null; }
    }

    private static LocalDateTime findBestSlot(LocalDateTime start, LocalDateTime end, int duration,
                                             LocalDateTime target, int preferredHour,
                                             List<Task> tasks, LocalDate deadline) {
        if (end.isBefore(start)) return null;
        List<LocalDateTime> candidates = new ArrayList<>();
        LocalDateTime cursor = roundUp(start, SLOT_STEP_MINUTES);
        while (!cursor.isAfter(end)) {
            if (fits(cursor, duration, tasks, deadline)) candidates.add(cursor);
            cursor = cursor.plusMinutes(SLOT_STEP_MINUTES);
        }
        if (candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingLong(candidate -> target != null
                ? Math.abs(Duration.between(target, candidate).toMinutes())
                : Duration.between(start.toLocalDate().atStartOfDay(), candidate).toDays() * 1440
                + Math.abs(candidate.getHour() * 60L + candidate.getMinute() - preferredHour * 60L)));
        return candidates.get(0);
    }

    private static boolean fits(LocalDateTime start, int duration, List<Task> tasks, LocalDate deadline) {
        LocalDateTime end = start.plusMinutes(duration);
        if (deadline != null && end.toLocalDate().isAfter(deadline)) return false;
        for (Task task : tasks) {
            if (task == null || task.done || task.date == null) continue;
            LocalDate taskDate = parseDate(task.date);
            if (taskDate == null) continue;
            int startMinutes = Math.max(0, Math.min(1439, task.minutes));
            LocalDateTime occupiedStart = taskDate.atStartOfDay().plusMinutes(startMinutes);
            LocalDateTime occupiedEnd = occupiedStart.plusMinutes(Math.max(0, task.duration));
            if (start.isBefore(occupiedEnd) && end.isAfter(occupiedStart)) return false;
        }
        return true;
    }

    private static LocalDateTime roundUp(LocalDateTime time, int minutes) {
        LocalDateTime minute = time.withSecond(0).withNano(0);
        int remainder = minute.getMinute() % minutes;
        return remainder == 0 ? minute : minute.plusMinutes(minutes - remainder);
    }

    private static LocalDateTime min(LocalDateTime left, LocalDateTime right) {
        return left.isBefore(right) ? left : right;
    }

    private static Priority inferPriority(LocalDate deadline, LocalDate today) {
        if (deadline == null) return Priority.MEDIUM;
        long days = java.time.temporal.ChronoUnit.DAYS.between(today, deadline);
        if (days <= 1) return Priority.HIGH;
        if (days <= 3) return Priority.MEDIUM;
        return Priority.LOW;
    }

    private static String inferCategory(String title) {
        String text = title.toLowerCase(java.util.Locale.ROOT);
        if (containsAny(text, "study", "exam", "homework", "lesson", "revision", "درس", "امتحان", "مراجعة")) return "study";
        if (containsAny(text, "work", "meeting", "project", "client", "travail", "réunion", "خدمة", "اجتماع")) return "work";
        if (containsAny(text, "doctor", "gym", "walk", "health", "sport", "طبيب", "رياضة", "صحة")) return "health";
        return "personal";
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) if (text.contains(keyword)) return true;
        return false;
    }

    public static final class BatchRecommendation {
        public final List<Task> tasks;
        public final int alreadyScheduled;
        public final String failureMessage;

        private BatchRecommendation(List<Task> tasks, int alreadyScheduled, String failureMessage) {
            this.tasks = tasks;
            this.alreadyScheduled = alreadyScheduled;
            this.failureMessage = failureMessage;
        }

        private static BatchRecommendation success(List<Task> tasks, int alreadyScheduled) {
            return new BatchRecommendation(tasks, alreadyScheduled, null);
        }

        private static BatchRecommendation failure(String message) {
            return new BatchRecommendation(new ArrayList<>(), 0, message);
        }

        public boolean isAvailable() { return failureMessage == null; }
    }
    public static final class Recommendation {
        public final Task task;
        public final String reason;
        public final double confidence;
        public final boolean needsClarification;
        public final boolean timeAdjusted;
        public final String clarificationQuestion;

        private Recommendation(Task task, String reason, double confidence,
                               boolean needsClarification, boolean timeAdjusted, String question) {
            this.task = task;
            this.reason = reason == null ? "" : reason;
            this.confidence = confidence;
            this.needsClarification = needsClarification;
            this.timeAdjusted = timeAdjusted;
            this.clarificationQuestion = question;
        }

        private static Recommendation ready(Task task, String reason, double confidence, boolean adjusted) {
            return new Recommendation(task, reason, confidence, false, adjusted, null);
        }

        private static Recommendation needsClarification(String question, String reason, double confidence) {
            return new Recommendation(null, reason, confidence, true, false, question);
        }

        private static Recommendation notActionable(String reason) {
            return new Recommendation(null, reason, 1.0, false, false, null);
        }
    }
}
