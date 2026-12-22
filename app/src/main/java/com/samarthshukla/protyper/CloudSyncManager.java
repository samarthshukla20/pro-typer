package com.samarthshukla.protyper;

import android.content.Context;
import androidx.annotation.NonNull;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import java.util.HashMap;
import java.util.Map;

public class CloudSyncManager {

    public interface SyncCallback {
        void onSyncSuccess(boolean restoredFromCloud);
        void onSyncError(String message);
    }

    public static boolean isSignedIn() {
        FirebaseUser user = getCurrentUser();
        return user != null && !user.isAnonymous();
    }

    public static FirebaseUser getCurrentUser() {
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    public static void pushToCloud(Context context) {
        FirebaseUser user = getCurrentUser();
        if (user == null) return;

        DatabaseReference userRef = FirebaseDatabase.getInstance()
                .getReference("users")
                .child(user.getUid());

        Map<String, Object> updates = new HashMap<>();
        if (user.getDisplayName() != null && !user.getDisplayName().isEmpty()) {
            updates.put("username", user.getDisplayName());
        }
        if (user.getEmail() != null) {
            updates.put("email", user.getEmail());
        }
        updates.put("history_json", HistoryManager.getRawHistoryJson(context));
        updates.put("last_updated", System.currentTimeMillis());

        userRef.updateChildren(updates);
    }

    public static void syncOnLogin(Context context, SyncCallback callback) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            callback.onSyncError("Not signed in");
            return;
        }

        String guestId = XpManager.getGuestUserId(context);
        String googleUid = user.getUid();

        StatsManager.migrateGuestStatsToGoogle(guestId, googleUid, () -> {
            XpManager.migrateGuestXpToGoogle(context, () -> {
                DatabaseReference userRef = FirebaseDatabase.getInstance()
                        .getReference("users")
                        .child(googleUid);

                userRef.addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        boolean hasExistingData = snapshot.exists() && snapshot.hasChild("total_xp");

                        if (snapshot.hasChild("history_json")) {
                            String cloudHistory = snapshot.child("history_json").getValue(String.class);
                            HistoryManager.restoreHistoryJson(context, cloudHistory);
                        }

                        pushToCloud(context);
                        callback.onSyncSuccess(hasExistingData);
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        callback.onSyncError(error.getMessage());
                    }
                });
            });
        });
    }
}