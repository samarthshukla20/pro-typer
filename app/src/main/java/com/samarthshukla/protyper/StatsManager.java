package com.samarthshukla.protyper;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import java.util.HashMap;

public class StatsManager {

    public interface MigrationCallback {
        void onSuccess();
        void onError(String message);
    }

    // 1. MULTIPLAYER ENGINE (Tracks Wins, Matches, and Speeds)

    public static void saveMultiplayerStats(
            String userId,
            int currentWpm,
            boolean isWin,
            SaveCallback callback
    ) {
        if (userId == null || userId.isEmpty()) {
            if (callback != null) {
                callback.onComplete(false, "Invalid user ID");
            }
            return;
        }

        DatabaseReference statsRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(userId);

        statsRef.runTransaction(new Transaction.Handler() {

            @NonNull
            @Override
            public Transaction.Result doTransaction(
                    @NonNull MutableData currentData
            ) {

                Integer highest = currentData.child("highest_wpm")
                        .getValue(Integer.class);

                Integer matches = currentData.child("total_matches")
                        .getValue(Integer.class);

                Integer multiplayer = currentData.child("multiplayer_matches")
                        .getValue(Integer.class);

                Integer wins = currentData.child("matches_won")
                        .getValue(Integer.class);

                Integer wpmSum = currentData.child("total_wpm_sum")
                        .getValue(Integer.class);

                int highestWpm = highest == null ? 0 : highest;
                int totalMatches = matches == null ? 0 : matches;
                int multiplayerMatches = multiplayer == null ? 0 : multiplayer;
                int matchesWon = wins == null ? 0 : wins;
                int totalWpmSum = wpmSum == null ? 0 : wpmSum;

                currentData.child("highest_wpm")
                        .setValue(Math.max(highestWpm, currentWpm));

                currentData.child("total_matches")
                        .setValue(totalMatches + 1);

                currentData.child("multiplayer_matches")
                        .setValue(multiplayerMatches + 1);

                currentData.child("matches_won")
                        .setValue(matchesWon + (isWin ? 1 : 0));

                currentData.child("total_wpm_sum")
                        .setValue(totalWpmSum + currentWpm);

                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(
                    DatabaseError error,
                    boolean committed,
                    DataSnapshot snapshot
            ) {

                if (callback != null) {
                    if (error == null && committed) {
                        callback.onComplete(true, null);
                    } else {
                        callback.onComplete(
                                false,
                                error != null
                                        ? error.getMessage()
                                        : "Stats update was not committed"
                        );
                    }
                }
            }
        });
    }

    // Keep the old method for existing calls that don't need a callback.
    public static void saveMultiplayerStats(
            String userId,
            int currentWpm,
            boolean isWin
    ) {
        saveMultiplayerStats(userId, currentWpm, isWin, null);
    }


    // 2. SOLO ENGINE (Protects Win Rate, updates everything else)
    public static void saveSoloStats(String userId, int currentWpm) {
        if (userId == null || userId.isEmpty()) return;
        DatabaseReference statsRef = FirebaseDatabase.getInstance().getReference("users").child(userId);

        statsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                int highestWpm = snapshot.hasChild("highest_wpm") ? snapshot.child("highest_wpm").getValue(Integer.class) : 0;
                int totalMatches = snapshot.hasChild("total_matches") ? snapshot.child("total_matches").getValue(Integer.class) : 0;
                int totalWpmSum = snapshot.hasChild("total_wpm_sum") ? snapshot.child("total_wpm_sum").getValue(Integer.class) : 0;

                if (currentWpm > highestWpm) highestWpm = currentWpm;
                totalMatches++;
                totalWpmSum += currentWpm;

                HashMap<String, Object> updates = new HashMap<>();
                updates.put("highest_wpm", highestWpm);
                updates.put("total_matches", totalMatches);
                updates.put("total_wpm_sum", totalWpmSum);

                statsRef.updateChildren(updates);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    public interface SaveCallback {
        void onComplete(boolean success, String errorMessage);
    }


    // 3. GUEST-TO-GOOGLE STATS MIGRATION

    public static void migrateGuestStatsToGoogle(
            String[] guestIds,
            String googleUid,
            MigrationCallback callback
    ) {
        migrateGuestStatsAtIndex(guestIds, 0, googleUid, callback);
    }

    private static void migrateGuestStatsAtIndex(
            String[] guestIds,
            int index,
            String googleUid,
            MigrationCallback callback
    ) {
        if (index >= guestIds.length) {
            callback.onSuccess();
            return;
        }

        String guestId = guestIds[index];

        DatabaseReference guestRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(guestId);

        DatabaseReference googleRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(googleUid);

        guestRef.addListenerForSingleValueEvent(new ValueEventListener() {

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {

                int totalMatches = getIntValue(snapshot, "total_matches");
                int multiplayerMatches = getIntValue(snapshot, "multiplayer_matches");
                int matchesWon = getIntValue(snapshot, "matches_won");
                int totalWpmSum = getIntValue(snapshot, "total_wpm_sum");
                int highestWpm = getIntValue(snapshot, "highest_wpm");

                googleRef.runTransaction(new Transaction.Handler() {

                    @NonNull
                    @Override
                    public Transaction.Result doTransaction(
                            @NonNull MutableData currentData
                    ) {
                        MutableData marker = currentData
                                .child("guest_migrations")
                                .child(guestId)
                                .child("stats");

                        Boolean alreadyMigrated =
                                marker.getValue(Boolean.class);

                        if (Boolean.TRUE.equals(alreadyMigrated)) {
                            return Transaction.abort();
                        }

                        int currentTotalMatches =
                                getMutableInt(currentData, "total_matches");

                        int currentMultiplayerMatches =
                                getMutableInt(currentData, "multiplayer_matches");

                        int currentMatchesWon =
                                getMutableInt(currentData, "matches_won");

                        int currentTotalWpmSum =
                                getMutableInt(currentData, "total_wpm_sum");

                        int currentHighestWpm =
                                getMutableInt(currentData, "highest_wpm");

                        currentData.child("total_matches")
                                .setValue(currentTotalMatches + totalMatches);

                        currentData.child("multiplayer_matches")
                                .setValue(currentMultiplayerMatches + multiplayerMatches);

                        currentData.child("matches_won")
                                .setValue(currentMatchesWon + matchesWon);

                        currentData.child("total_wpm_sum")
                                .setValue(currentTotalWpmSum + totalWpmSum);

                        currentData.child("highest_wpm")
                                .setValue(Math.max(currentHighestWpm, highestWpm));

                        marker.setValue(true);

                        return Transaction.success(currentData);
                    }

                    @Override
                    public void onComplete(
                            DatabaseError error,
                            boolean committed,
                            DataSnapshot currentData
                    ) {
                        if (error != null) {
                            callback.onError(error.getMessage());
                            return;
                        }

                        // committed=false without an error means the
                        // migration marker already existed.
                        migrateGuestStatsAtIndex(
                                guestIds,
                                index + 1,
                                googleUid,
                                callback
                        );
                    }
                });
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.onError(error.getMessage());
            }
        });
    }

    private static int getIntValue(DataSnapshot snapshot, String key) {
        Integer value = snapshot.child(key).getValue(Integer.class);
        return value == null ? 0 : value;
    }

    private static int getMutableInt(MutableData data, String key) {
        Integer value = data.child(key).getValue(Integer.class);
        return value == null ? 0 : value;
    }
}