# Context-aware task proposal API

The chat implementation can keep its Gemini transport and use these Android classes for
the app's own context and validation layer:

1. Build context from the signed-in user's current task list:

   ```java
   List<Task> tasks = new TaskStore(context).getAll();
   String contextJson = TaskContextSummary.from(tasks).toJson();
   ```

   Pass `contextJson` alongside the user's request to Gemini. It includes upcoming task
   schedules, overdue count, recent completion patterns, average completed duration, and
   the user's most common completion hour. It does not include the user's email.

2. Parse Gemini's JSON proposal and fit it against the current schedule:

   ```java
   TaskProposal proposal = TaskProposal.fromGeminiJson(geminiResponse);
   TaskContextRecommender.Recommendation recommendation =
       TaskContextRecommender.recommend(proposal, tasks);
   ```

3. If `recommendation.needsClarification` is true, show
   `recommendation.clarificationQuestion`. Otherwise show `recommendation.task` in an
   editable preview. The chat flow must wait for the user's confirmation before calling
   `new TaskStore(context).add(recommendation.task)`.

4. After the user's choice, record only the decision signal locally:

   ```java
   RecommendationFeedbackStore.record(context, SessionManager.getEmail(context),
       proposal, RecommendationFeedbackStore.ACCEPTED, recommendation.task);
   ```

   Use `EDITED` or `REJECTED` for the other outcomes. Feedback stays on this device and
   is capped at the latest 200 decisions; it is not uploaded to Firebase.

`TaskContextRecommender` uses a transparent scheduling baseline: keeps a free Gemini
time if possible, otherwise finds a free 15-minute slot near the suggestion (or the
user's preferred completion hour), avoids task overlap, derives a missing priority from
deadline distance, and asks a question instead of inventing a missing date/time. It does
not save tasks itself.
