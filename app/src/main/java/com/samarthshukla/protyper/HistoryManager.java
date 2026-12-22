
package com.samarthshukla.protyper;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryManager {

    private static final String PREFS_NAME = "GameHistoryPrefs";
    private static final String KEY_HISTORY_LIST = "history_list";
    private static final int MAX_HISTORY_SIZE = 20;
    private static final Gson gson = new Gson();

    // Get a separate history key for each account.
    private static String getHistoryKey(Context context) {

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user != null && !user.isAnonymous()) {
            return "history_google_" + user.getUid();
        }

        return "history_guest_" + XpManager.getGlobalUserId(context);
    }

    public static List<GameHistory> getHistory(Context context) {

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String key = getHistoryKey(context);
        String json = prefs.getString(key, "");

        // Migrate old shared history to the guest's scoped history.
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if ((json.isEmpty() || json.equals("[]"))
                && (user == null || user.isAnonymous())) {

            String oldJson = prefs.getString(KEY_HISTORY_LIST, "");

            if (!oldJson.isEmpty() && !oldJson.equals("[]")) {
                json = oldJson;
                prefs.edit().putString(key, oldJson).apply();
            }
        }

        if (!json.isEmpty()) {
            Type listType = new TypeToken<List<GameHistory>>() {}.getType();

            List<GameHistory> history = gson.fromJson(json, listType);

            return history == null ? new ArrayList<>() : history;
        }

        return new ArrayList<>();
    }

    public static void saveHistory(
            Context context,
            List<GameHistory> historyList
    ) {

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String json = gson.toJson(historyList);

        prefs.edit()
                .putString(getHistoryKey(context), json)
                .apply();
    }

    public static void addHistory(Context context, GameHistory newHistory) {

        List<GameHistory> historyList = getHistory(context);

        if (newHistory.getDateTime() == null) {
            newHistory.setDateTime(getCurrentTimestamp());
        }

        historyList.add(0, newHistory);

        if (historyList.size() > MAX_HISTORY_SIZE) {
            historyList.remove(historyList.size() - 1);
        }

        saveHistory(context, historyList);

        CloudSyncManager.pushToCloud(context);
    }

    public static void clearHistory(Context context) {

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        prefs.edit()
                .remove(getHistoryKey(context))
                .apply();

        CloudSyncManager.pushToCloud(context);
    }

    public static String getRawHistoryJson(Context context) {

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String json = prefs.getString(getHistoryKey(context), "");

        return json.isEmpty() ? "[]" : json;
    }

    // Restore history only into the currently signed-in account's local key.
    public static void restoreHistoryJson(
            Context context,
            String cloudJson
    ) {

        if (cloudJson == null || cloudJson.isEmpty()
                || cloudJson.equals("[]")) {
            return;
        }

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String key = getHistoryKey(context);
        String localJson = prefs.getString(key, "");

        if (localJson.isEmpty() || localJson.equals("[]")) {
            prefs.edit()
                    .putString(key, cloudJson)
                    .apply();
        }
    }

    // Read history belonging to a particular guest ID.
    private static List<GameHistory> getGuestHistory(
            Context context,
            String guestId
    ) {

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String json = prefs.getString(
                "history_guest_" + guestId, ""
        );

        if (json.isEmpty() && guestId.equals(
                prefs.getString("guest_id", null))) {
            json = prefs.getString(KEY_HISTORY_LIST, "");
        }

        if (json.isEmpty()) {
            return new ArrayList<>();
        }

        Type listType = new TypeToken<List<GameHistory>>() {}.getType();

        List<GameHistory> history = gson.fromJson(json, listType);

        return history == null ? new ArrayList<>() : history;
    }

    // Copy guest history into a genuinely new Google account.
    public static void copyGuestHistoryToGoogle(
            Context context,
            String[] guestIds
    ) {

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || user.isAnonymous()) {
            return;
        }

        SharedPreferences prefs = context.getSharedPreferences(
                PREFS_NAME, Context.MODE_PRIVATE
        );

        String googleHistoryKey = "history_google_" + user.getUid();

        String existingHistory = prefs.getString(
                googleHistoryKey, ""
        );

        // Do not overwrite existing Google account history.
        if (!existingHistory.isEmpty() && !existingHistory.equals("[]")) {
            return;
        }

        List<GameHistory> combinedHistory = new ArrayList<>();

        for (String guestId : guestIds) {

            List<GameHistory> guestHistory =
                    getGuestHistory(context, guestId);

            for (GameHistory item : guestHistory) {

                if (combinedHistory.size() >= MAX_HISTORY_SIZE) {
                    break;
                }

                combinedHistory.add(item);
            }

            if (combinedHistory.size() >= MAX_HISTORY_SIZE) {
                break;
            }
        }

        if (!combinedHistory.isEmpty()) {
            prefs.edit()
                    .putString(
                            googleHistoryKey,
                            gson.toJson(combinedHistory)
                    )
                    .apply();
        }
    }

    private static String getCurrentTimestamp() {

        SimpleDateFormat sdf = new SimpleDateFormat(
                "dd-MMM-yyyy hh:mm a",
                Locale.getDefault()
        );

        return sdf.format(new Date());
    }
}