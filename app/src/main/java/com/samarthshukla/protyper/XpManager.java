package com.samarthshukla.protyper;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;
import com.google.firebase.database.ValueEventListener;
import java.util.UUID;
import java.util.ArrayList;

public class XpManager {

    public interface MigrationCallback {
        void onSuccess();
        void onError(String message);
    }

    // ==========================================
    // 1. SINGLE PLAYER MODE
    // ==========================================
    public static int calculateSinglePlayerXp(int difficultyMode, int correctWords) {
        int xpPerWord = 0;
        if (difficultyMode == 1) xpPerWord = 1;
        else if (difficultyMode == 2) xpPerWord = 3;
        else if (difficultyMode == 3) xpPerWord = 5;

        return correctWords * xpPerWord;
    }

    // ==========================================
    // 2. PARAGRAPH MODE
    // ==========================================
    public static int getParagraphBaseXp(int wpm, int accuracy) {
        return (int) ((wpm * (float) accuracy) / 100f);
    }

    public static int getParagraphCompletionBonus(boolean isCompleted) {
        return isCompleted ? 20 : 0;
    }

    public static int getParagraphSpeedBonus(int wpm, int accuracy) {
        if (accuracy > 80) {
            if (wpm >= 91) return 50;
            if (wpm >= 61) return 45;
            if (wpm >= 31) return 30;
            return 15;
        }
        return 0;
    }

    public static int calculateParagraphXp(int wpm, int accuracy, boolean isCompleted) {
        return getParagraphBaseXp(wpm, accuracy)
                + getParagraphCompletionBonus(isCompleted)
                + getParagraphSpeedBonus(wpm, accuracy);
    }

    // ==========================================
    // 3. MULTIPLAYER MODE
    // ==========================================
    public static int getMultiplayerBaseXp(int wpm, int accuracy) {
        return (int) ((wpm * (float) accuracy) / 100f);
    }

    public static int getMultiplayerResultBonus(String result) {
        String safeResult = result != null ? result.toLowerCase() : "lose";
        if (safeResult.equals("win")) return 75;
        if (safeResult.equals("draw")) return 30;
        return 0;
    }

    public static int getMultiplayerMilestoneBonus(int accuracy, String result) {
        if (accuracy > 80) {
            String safeResult = result != null ? result.toLowerCase() : "lose";
            if (safeResult.equals("win")) return 50;
            if (safeResult.equals("draw")) return 30;
            if (safeResult.equals("lose")) return 10;
        }
        return 0;
    }

    public static int calculateMultiplayerXp(int wpm, int accuracy, String result) {
        return getMultiplayerBaseXp(wpm, accuracy)
                + getMultiplayerResultBonus(result)
                + getMultiplayerMilestoneBonus(accuracy, result);
    }

    // ==========================================
    // 4. ADS
    // ==========================================
    public static int getAdBonusXp() {
        return 10;
    }

    // ==========================================
    // 5. PROGRESSION MATH (LEVELS & TITLES)
    // ==========================================
    public static int getXpRequiredForNextLevel(int currentLevel) {
        int totalXp = 0;

        if (currentLevel >= 1) {
            int levelsInTier = Math.min(currentLevel, 10);
            totalXp += levelsInTier * 500;
        }
        if (currentLevel > 10) {
            int levelsInTier = Math.min(currentLevel - 10, 10);
            totalXp += levelsInTier * 1000;
        }
        if (currentLevel > 20) {
            int levelsInTier = Math.min(currentLevel - 20, 10);
            totalXp += levelsInTier * 1500;
        }
        if (currentLevel > 30) {
            int levelsInTier = Math.min(currentLevel - 30, 10);
            totalXp += levelsInTier * 2000;
        }
        if (currentLevel > 40) {
            int levelsInTier = currentLevel - 40;
            totalXp += levelsInTier * 2500;
        }

        return totalXp;
    }

    public static String getTitleForLevel(int level) {
        if (level >= 1 && level <= 10) return "Keystroke";
        else if (level >= 11 && level <= 20) return "Sprinter";
        else if (level >= 21 && level <= 30) return "Velocity";
        else if (level >= 31 && level <= 40) return "Supersonic";
        else if (level >= 41) return "Lightspeed";
        return "Keystroke";
    }

    // ==========================================
    // 6. GLOBAL FIREBASE SAVER
    // ==========================================
    // Original XP saver for single-player modes
    public static void saveXpToFirebase(String userId, int xpToAdd) {

        if (userId == null || xpToAdd <= 0) return;

        DatabaseReference userRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(userId);

        userRef.runTransaction(new Transaction.Handler() {

            @NonNull
            @Override
            public Transaction.Result doTransaction(
                    @NonNull MutableData currentData
            ) {

                Integer currentXp =
                        currentData.child("total_xp").getValue(Integer.class);

                if (currentXp == null) currentXp = 0;

                Integer currentLevel =
                        currentData.child("level").getValue(Integer.class);

                if (currentLevel == null) currentLevel = 1;

                int newTotalXp = currentXp + xpToAdd;
                int newLevel = currentLevel;

                while (newTotalXp >= getXpRequiredForNextLevel(newLevel)) {
                    newLevel++;
                }

                currentData.child("total_xp").setValue(newTotalXp);
                currentData.child("level").setValue(newLevel);
                currentData.child("current_title")
                        .setValue(getTitleForLevel(newLevel));

                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(
                    @Nullable DatabaseError error,
                    boolean committed,
                    @Nullable DataSnapshot currentData
            ) {
                if (error != null) {
                    android.util.Log.e(
                            "XpManager",
                            "XP save failed: " + error.getMessage()
                    );
                }
            }
        });
    }

    public static void saveXpToFirebase(String userId, int xpToAdd, String matchId) {

        if (userId == null || userId.isEmpty()
                || xpToAdd <= 0
                || matchId == null || matchId.isEmpty()) {
            return;
        }

        DatabaseReference userRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(userId);

        userRef.runTransaction(new Transaction.Handler() {

            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {

                // Check whether XP has already been awarded for this match
                MutableData awardMarker = currentData
                        .child("multiplayer_xp_awards")
                        .child(matchId);

                Boolean alreadyAwarded = awardMarker.getValue(Boolean.class);

                if (Boolean.TRUE.equals(alreadyAwarded)) {
                    return Transaction.abort();
                }

                Integer currentXp = currentData.child("total_xp")
                        .getValue(Integer.class);

                if (currentXp == null) {
                    currentXp = 0;
                }

                Integer currentLevel = currentData.child("level")
                        .getValue(Integer.class);

                if (currentLevel == null) {
                    currentLevel = 1;
                }

                int newTotalXp = currentXp + xpToAdd;

                int newLevel = currentLevel;

                while (newTotalXp >= getXpRequiredForNextLevel(newLevel)) {
                    newLevel++;
                }

                String newTitle = getTitleForLevel(newLevel);

                currentData.child("total_xp").setValue(newTotalXp);
                currentData.child("level").setValue(newLevel);
                currentData.child("current_title").setValue(newTitle);

                // Mark this match as already rewarded
                awardMarker.setValue(true);

                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(
                    @Nullable DatabaseError error,
                    boolean committed,
                    @Nullable DataSnapshot currentData
            ) {
                if (error != null) {
                    Log.e("XpManager", "Failed to save multiplayer XP: "
                            + error.getMessage());
                }
            }
        });
    }

    // ==========================================
    // 7. GLOBAL PLAYER ID & GUEST-TO-GOOGLE MERGE
    // ==========================================
    public static String getGlobalUserId(Context context) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        SharedPreferences prefs = context.getSharedPreferences(
                "AppPrefs", Context.MODE_PRIVATE
        );

        // Google account
        if (user != null && !user.isAnonymous()) {
            return user.getUid();
        }

        // Guest account: retain the same guest ID across sign-outs
        String guestId = prefs.getString("guest_id", null);

        if (guestId != null && !guestId.isEmpty()) {
            return guestId;
        }

        // First anonymous session
        if (user != null && user.isAnonymous()) {
            guestId = user.getUid();

            prefs.edit()
                    .putString("guest_id", guestId)
                    .apply();

            return guestId;
        }

        return getGuestUserId(context);
    }


    public static String getGuestUserId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(
                "AppPrefs", Context.MODE_PRIVATE
        );

        String userId = prefs.getString("global_user_id", null);

        if (userId == null) {
            userId = "PLAYER_" +
                    UUID.randomUUID().toString()
                            .replace("-", "")
                            .substring(0, 15);

            prefs.edit()
                    .putString("global_user_id", userId)
                    .apply();
        }

        return userId;
    }


    public static String[] getGuestUserIds(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(
                "AppPrefs", Context.MODE_PRIVATE
        );

        ArrayList<String> guestIds = new ArrayList<>();

        String savedGuestId = prefs.getString("guest_id", null);
        String legacyGuestId = getGuestUserId(context);

        if (savedGuestId != null && !savedGuestId.isEmpty()
                && !guestIds.contains(savedGuestId)) {
            guestIds.add(savedGuestId);
        }

        if (legacyGuestId != null && !guestIds.contains(legacyGuestId)) {
            guestIds.add(legacyGuestId);
        }

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user != null && user.isAnonymous()
                && !guestIds.contains(user.getUid())) {
            guestIds.add(user.getUid());
        }

        return guestIds.toArray(new String[0]);
    }



    public static void migrateGuestXpToGoogle(
            String[] guestIds,
            String googleUid,
            MigrationCallback callback
    ) {
        migrateGuestXpAtIndex(guestIds, 0, googleUid, callback);
    }

    private static void migrateGuestXpAtIndex(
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

        guestRef.child("total_xp")
                .addListenerForSingleValueEvent(new ValueEventListener() {

                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {

                        Integer guestXpValue = snapshot.getValue(Integer.class);
                        int guestXp = guestXpValue == null ? 0 : guestXpValue;

                        googleRef.runTransaction(new Transaction.Handler() {

                            @NonNull
                            @Override
                            public Transaction.Result doTransaction(
                                    @NonNull MutableData currentData
                            ) {
                                MutableData marker = currentData
                                        .child("guest_migrations")
                                        .child(guestId)
                                        .child("xp");

                                Boolean alreadyMigrated =
                                        marker.getValue(Boolean.class);

                                if (Boolean.TRUE.equals(alreadyMigrated)) {
                                    return Transaction.abort();
                                }

                                Integer currentXpValue =
                                        currentData.child("total_xp")
                                                .getValue(Integer.class);

                                int currentXp = currentXpValue == null
                                        ? 0 : currentXpValue;

                                int newTotalXp = currentXp + guestXp;

                                int newLevel = 1;

                                while (newTotalXp >=
                                        getXpRequiredForNextLevel(newLevel)) {
                                    newLevel++;
                                }

                                currentData.child("total_xp")
                                        .setValue(newTotalXp);

                                currentData.child("level")
                                        .setValue(newLevel);

                                currentData.child("current_title")
                                        .setValue(getTitleForLevel(newLevel));

                                currentData.child("guest_migrations")
                                        .child(guestId)
                                        .child("xp")
                                        .setValue(true);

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

                                migrateGuestXpAtIndex(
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
}