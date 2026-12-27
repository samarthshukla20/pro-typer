package com.samarthshukla.protyper;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import com.google.firebase.auth.FirebaseAuth;

public class ProfileFragment extends Fragment {

    private TextView tvPlayerTitle, tvRankUpHint, tvXpEarned, tvXpRemaining, tvPlayerId;
    private TextView tvRangeKeystroke, tvRangeSprinter, tvRangeVelocity, tvRangeSupersonic, tvRangeLightspeed;
    private TextView tvSyncTitle, tvSyncStatus;
    private MaterialButton btnGoogleSync;
    private android.widget.ImageView ivCurrentBadge;
    private TextView tvProfileTopSpeed, tvProfileAvgSpeed, tvProfileMatches, tvProfileWinRate;
    private ProgressBar xpProgressBar;
    private com.google.android.material.card.MaterialCardView cardTierKeystroke, cardTierSprinter, cardTierVelocity, cardTierSupersonic, cardTierLightspeed;
    private HorizontalScrollView rankScrollView;
    private DatabaseReference userRef;
    private ValueEventListener userListener;
    private FirebaseAuth.AuthStateListener profileAuthListener;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        // Bind Cloud Sync Card Elements
        tvSyncTitle   = view.findViewById(R.id.tvSyncTitle);
        tvSyncStatus  = view.findViewById(R.id.tvSyncStatus);
        btnGoogleSync = view.findViewById(R.id.btnGoogleSync);

        // Bind ID Card Elements
        tvPlayerTitle  = view.findViewById(R.id.tvPlayerTitle);
        ivCurrentBadge = view.findViewById(R.id.ivCurrentBadge);
        tvRankUpHint   = view.findViewById(R.id.tvRankUpHint);
        tvXpEarned     = view.findViewById(R.id.tvXpEarned);
        tvXpRemaining  = view.findViewById(R.id.tvXpRemaining);
        xpProgressBar  = view.findViewById(R.id.xpProgressBar);

        rankScrollView = view.findViewById(R.id.rankScrollView);

        tvRangeKeystroke  = view.findViewById(R.id.tvRangeKeystroke);
        tvRangeSprinter   = view.findViewById(R.id.tvRangeSprinter);
        tvRangeVelocity   = view.findViewById(R.id.tvRangeVelocity);
        tvRangeSupersonic = view.findViewById(R.id.tvRangeSupersonic);
        tvRangeLightspeed = view.findViewById(R.id.tvRangeLightspeed);
        tvPlayerId        = view.findViewById(R.id.tvPlayerId);

        // Bind Rank Tier Cards
        cardTierKeystroke  = view.findViewById(R.id.cardTierKeystroke);
        cardTierSprinter   = view.findViewById(R.id.cardTierSprinter);
        cardTierVelocity   = view.findViewById(R.id.cardTierVelocity);
        cardTierSupersonic = view.findViewById(R.id.cardTierSupersonic);
        cardTierLightspeed = view.findViewById(R.id.cardTierLightspeed);

        tvProfileTopSpeed = view.findViewById(R.id.tvProfileTopSpeed);
        tvProfileAvgSpeed = view.findViewById(R.id.tvProfileAvgSpeed);
        tvProfileMatches  = view.findViewById(R.id.tvProfileMatches);
        tvProfileWinRate  = view.findViewById(R.id.tvProfileWinRate);

        ImageButton btnHowToPlay = view.findViewById(R.id.btnHowToPlay);
        ImageButton btnAbout     = view.findViewById(R.id.btnAbout);
        ImageButton btnSettings  = view.findViewById(R.id.btnSettings);

        MainActivity mainActivity = (MainActivity) requireActivity();
        mainActivity.applySquishAnimation(btnHowToPlay);
        mainActivity.applySquishAnimation(btnAbout);

        btnHowToPlay.setOnClickListener(v -> mainActivity.showHowToPlayPopup());
        btnAbout.setOnClickListener(v -> startActivity(new Intent(getActivity(), AboutActivity.class)));
        btnSettings.setOnClickListener(v -> startActivity(new Intent(getActivity(), SettingsActivity.class)));

        setupCloudSyncCard();

        profileAuthListener = firebaseAuth -> {
            if (!isAdded()) return;

            FirebaseUser user = firebaseAuth.getCurrentUser();

            updateSyncCardUI();

            if (user == null || user.isAnonymous()) {
                resetProfileUI();
            }

            reloadDashboardForActiveAccount();
        };

        cardTierKeystroke.setOnClickListener(v -> showBadgeDialog(
                R.drawable.ic_keystroke, "Keystroke", "Levels 1 - 10", android.graphics.Color.parseColor("#64B5F6"),
                "The starting line. You are learning the ropes and getting your fingers warmed up for the arena."
        ));

        cardTierSprinter.setOnClickListener(v -> showBadgeDialog(
                R.drawable.ic_sprinter, "Sprinter", "Levels 11 - 20", android.graphics.Color.parseColor("#64B5F6"),
                "You're picking up the pace! Your muscle memory is locking in and your WPM is rising."
        ));

        cardTierVelocity.setOnClickListener(v -> showBadgeDialog(
                R.drawable.ic_velocity, "Velocity", "Levels 21 - 30", android.graphics.Color.parseColor("#FF7043"),
                "Blistering speed. You are now faster than the average typist and leaving opponents in the dust."
        ));

        cardTierSupersonic.setOnClickListener(v -> showBadgeDialog(
                R.drawable.ic_supersonic, "Supersonic", "Levels 31 - 40", android.graphics.Color.parseColor("#FFD700"),
                "Elite tier. Your hands move faster than sound. Only the most dedicated reach this rank."
        ));

        cardTierLightspeed.setOnClickListener(v -> showBadgeDialog(
                R.drawable.ic_lightspeed, "Lightspeed", "Level 40+", android.graphics.Color.parseColor("#00E5FF"),
                "The pinnacle of Pro Typer. You type at the speed of light. You are a legendary competitor."
        ));

        return view;
    }

    private void setupCloudSyncCard() {
        if (btnGoogleSync == null) return;
        updateSyncCardUI();

        btnGoogleSync.setOnClickListener(v -> {

            if (CloudSyncManager.isSignedIn()) {

                View dialogView = LayoutInflater.from(requireContext())
                        .inflate(R.layout.dialog_profile_signout, null);

                MaterialButton btnConfirm =
                        dialogView.findViewById(R.id.btnConfirmSignOut);

                TextView btnCancel =
                        dialogView.findViewById(R.id.btnCancelSignOut);

                androidx.appcompat.app.AlertDialog dialog =
                        new MaterialAlertDialogBuilder(requireContext())
                                .setView(dialogView)
                                .create();

                dialog.setOnShowListener(d -> {
                    if (dialog.getWindow() != null) {
                        dialog.getWindow().setBackgroundDrawableResource(
                                android.R.color.transparent
                        );
                    }

                    dialogView.setAlpha(0f);
                    dialogView.setScaleX(0.88f);
                    dialogView.setScaleY(0.88f);

                    dialogView.animate()
                            .alpha(1f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(280)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator())
                            .start();
                });

                btnConfirm.setOnClickListener(view -> {
                    dialog.dismiss();

                    GoogleAuthHelper.signOut(requireActivity(), () -> {
                        if (!isAdded()) return;

                        Toast.makeText(
                                getContext(),
                                "Signed out",
                                Toast.LENGTH_SHORT
                        ).show();
                    });
                });

                btnCancel.setOnClickListener(view -> dialog.dismiss());

                dialog.show();

            }
            else {
                showGoogleSignInDialog();
            }
        });
    }


    private void showGoogleSignInDialog() {

        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_google_sync, null);

        MaterialButton btnSignIn =
                dialogView.findViewById(R.id.btnDialogGoogleSignIn);

        TextView btnNotNow =
                dialogView.findViewById(R.id.btnDialogNotNow);

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(requireContext())
                        .setView(dialogView)
                        .create();

        dialog.setOnShowListener(d -> {

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(
                        android.R.color.transparent
                );
            }

            // Same entrance animation as the Home popup
            dialogView.setAlpha(0f);
            dialogView.setScaleX(0.88f);
            dialogView.setScaleY(0.88f);

            dialogView.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(280)
                    .setInterpolator(
                            new android.view.animation.DecelerateInterpolator()
                    )
                    .start();
        });

        btnSignIn.setOnClickListener(view -> {

            dialog.dismiss();

            if (!isAdded()) return;

            btnGoogleSync.setEnabled(false);
            btnGoogleSync.setText("Syncing...");

            GoogleAuthHelper.signInWithGoogle(
                    requireActivity(),
                    new GoogleAuthHelper.AuthCallback() {

                        @Override
                        public void onSuccess(
                                FirebaseUser user,
                                boolean restoredCloudData) {

                            if (!isAdded()) return;

                            btnGoogleSync.setEnabled(true);
                            updateSyncCardUI();
                            reloadDashboardForActiveAccount();

                            showSyncSuccessDialog(restoredCloudData);
                        }

                        @Override
                        public void onFailure(String errorMessage) {

                            if (!isAdded()) return;

                            btnGoogleSync.setEnabled(true);
                            updateSyncCardUI();

                            Toast.makeText(
                                    getContext(),
                                    "Sign-in cancelled or failed",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                    }
            );
        });

        btnNotNow.setOnClickListener(view -> dialog.dismiss());

        ((MainActivity) requireActivity()).applySquishAnimation(btnSignIn);

        dialog.show();
    }

    private void showSyncSuccessDialog(boolean restoredCloudData) {

        View dialogView = LayoutInflater.from(requireContext())
                .inflate(R.layout.dialog_sync_success, null);

        TextView tvMessage = dialogView.findViewById(R.id.tvSyncSuccessMessage);
        MaterialButton btnContinue = dialogView.findViewById(R.id.btnSyncSuccessDone);

        tvMessage.setText(restoredCloudData
                ? "Your cloud progress has been restored successfully."
                : "Your progress is now backed up to the cloud.");

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(requireContext())
                        .setView(dialogView)
                        .create();

        btnContinue.setOnClickListener(v -> dialog.dismiss());

        dialog.show();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );
        }
    }

    @Override
    public void onStart() {
        super.onStart();

        if (profileAuthListener != null) {
            FirebaseAuth.getInstance().addAuthStateListener(profileAuthListener);
        }
    }

    @Override
    public void onStop() {
        super.onStop();

        if (profileAuthListener != null) {
            FirebaseAuth.getInstance().removeAuthStateListener(profileAuthListener);
        }
    }

    private void updateSyncCardUI() {
        if (tvSyncTitle == null || tvSyncStatus == null || btnGoogleSync == null) return;

        FirebaseUser user = CloudSyncManager.getCurrentUser();

        if (user != null && !user.isAnonymous()) {
            String name = (user.getDisplayName() != null && !user.getDisplayName().isEmpty())
                    ? user.getDisplayName() : "Cloud Synced";
            tvSyncTitle.setText(name);
            tvSyncStatus.setText(user.getEmail() != null ? user.getEmail() : "Backed up to Google");
            btnGoogleSync.setText("Sign Out");
        } else {
            tvSyncTitle.setText("Cloud Save (Off)");
            tvSyncStatus.setText("Sign in with Google to back up your XP & stats");
            btnGoogleSync.setText("Sign In");
        }
    }

    private void reloadDashboardForActiveAccount() {
        if (userRef != null && userListener != null) {
            userRef.removeEventListener(userListener);
        }
        loadPlayerDashboard();
    }

    @Override
    public void onResume() {
        super.onResume();
        updateSyncCardUI();
        reloadDashboardForActiveAccount();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (userRef != null && userListener != null) {
            userRef.removeEventListener(userListener);
        }
    }

    private void loadPlayerDashboard() {
        String userId = XpManager.getGlobalUserId(requireContext());

        if (tvPlayerId != null) {
            if (userId == null || userId.isEmpty()) {
                tvPlayerId.setText("Unknown ID");
            }
            else {
                tvPlayerId.setText(userId);
            }
        }

        userRef = FirebaseDatabase.getInstance().getReference("users").child(userId);

        userListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!isAdded() || tvPlayerTitle == null) return;

                int totalXp = 0;
                int currentLevel = 1;

                if (snapshot.exists()) {
                    Integer dbXp = snapshot.child("total_xp").getValue(Integer.class);
                    Integer dbLevel = snapshot.child("level").getValue(Integer.class);
                    if (dbXp != null) totalXp = dbXp;
                    if (dbLevel != null) currentLevel = dbLevel;
                }

                int previousLevelXp = (currentLevel > 1) ? XpManager.getXpRequiredForNextLevel(currentLevel - 1) : 0;
                int nextLevelXp = XpManager.getXpRequiredForNextLevel(currentLevel);

                int xpInThisLevel = totalXp - previousLevelXp;
                int xpRequiredForNext = nextLevelXp - previousLevelXp;

                String title = XpManager.getTitleForLevel(currentLevel);

                tvPlayerTitle.setText(title);
                highlightActiveTier(title);

                if (tvRankUpHint != null) {
                    int xpToGo = nextLevelXp - totalXp;
                    tvRankUpHint.setText("Level " + currentLevel + " · Rank up at " + nextLevelXp + " XP");
                    tvXpEarned.setText(totalXp + " XP earned");
                    tvXpRemaining.setText(xpToGo + " XP to go");

                    xpProgressBar.setMax(xpRequiredForNext);

                    android.animation.ObjectAnimator.ofInt(xpProgressBar, "progress", xpProgressBar.getProgress(), xpInThisLevel)
                            .setDuration(800)
                            .start();
                }

                int highestWpm = 0;
                int totalMatches = 0;
                int totalWpmSum = 0;
                int multiplayerMatches = 0;
                int matchesWon = 0;

                if (snapshot.hasChild("highest_wpm") && snapshot.child("highest_wpm").getValue(Integer.class) != null)
                    highestWpm = snapshot.child("highest_wpm").getValue(Integer.class);
                if (snapshot.hasChild("total_matches") && snapshot.child("total_matches").getValue(Integer.class) != null)
                    totalMatches = snapshot.child("total_matches").getValue(Integer.class);
                if (snapshot.hasChild("total_wpm_sum") && snapshot.child("total_wpm_sum").getValue(Integer.class) != null)
                    totalWpmSum = snapshot.child("total_wpm_sum").getValue(Integer.class);
                if (snapshot.hasChild("multiplayer_matches") && snapshot.child("multiplayer_matches").getValue(Integer.class) != null)
                    multiplayerMatches = snapshot.child("multiplayer_matches").getValue(Integer.class);
                if (snapshot.hasChild("matches_won") && snapshot.child("matches_won").getValue(Integer.class) != null)
                    matchesWon = snapshot.child("matches_won").getValue(Integer.class);

                int avgWpm = (totalMatches > 0) ? (totalWpmSum / totalMatches) : 0;
                int winRate = (multiplayerMatches > 0) ? (int) (((float) matchesWon / multiplayerMatches) * 100) : 0;

                if (tvProfileTopSpeed != null) {
                    tvProfileTopSpeed.setText(highestWpm + " WPM");
                    tvProfileAvgSpeed.setText(avgWpm + " WPM");
                    tvProfileMatches.setText(String.valueOf(totalMatches));
                    tvProfileWinRate.setText(winRate + " %");

                    int colorAccent = ContextCompat.getColor(requireContext(), R.color.pro_accent);
                    int colorTextPrimary = ContextCompat.getColor(requireContext(), R.color.text_primary);

                    if (winRate >= 50) {
                        tvProfileWinRate.setTextColor(colorAccent);
                    } else if (winRate > 0) {
                        tvProfileWinRate.setTextColor(android.graphics.Color.parseColor("#EF4444"));
                    } else {
                        tvProfileWinRate.setTextColor(colorTextPrimary);
                    }
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        };
        userRef.addValueEventListener(userListener);
    }

    private void resetProfileUI() {
        tvPlayerTitle.setText("Keystroke");
        tvRankUpHint.setText("Level 1 · Rank up at 500 XP");
        tvXpEarned.setText("0 XP earned");
        tvXpRemaining.setText("500 XP to go");

        xpProgressBar.setProgress(0);

        ivCurrentBadge.setImageResource(R.drawable.ic_keystroke);

        tvProfileTopSpeed.setText("0 WPM");
        tvProfileAvgSpeed.setText("0 WPM");
        tvProfileMatches.setText("0");
        tvProfileWinRate.setText("0 %");

        if (tvPlayerId != null) {
            tvPlayerId.setText("Loading...");
        }

        highlightActiveTier("Keystroke");
    }

    private void highlightActiveTier(String title) {
        if (!isAdded() || getContext() == null) return;

        int cardBg = ContextCompat.getColor(requireContext(), R.color.bg_card);
        int inactiveStroke = ContextCompat.getColor(requireContext(), R.color.border_unfocused);
        int activeStroke = ContextCompat.getColor(requireContext(), R.color.pro_blue_primary);

        com.google.android.material.card.MaterialCardView[] allCards = {
                cardTierKeystroke, cardTierSprinter, cardTierVelocity,
                cardTierSupersonic, cardTierLightspeed
        };

        for (com.google.android.material.card.MaterialCardView card : allCards) {
            card.setCardBackgroundColor(cardBg);
            card.setStrokeColor(inactiveStroke);
            card.setStrokeWidth(2);
        }

        com.google.android.material.card.MaterialCardView activeCard;
        int badgeResId = R.drawable.ic_keystroke;

        if (title.equalsIgnoreCase("Sprinter")) {
            activeCard = cardTierSprinter;
            badgeResId = R.drawable.ic_sprinter;
        } else if (title.equalsIgnoreCase("Velocity")) {
            activeCard = cardTierVelocity;
            badgeResId = R.drawable.ic_velocity;
        } else if (title.equalsIgnoreCase("Supersonic")) {
            activeCard = cardTierSupersonic;
            badgeResId = R.drawable.ic_supersonic;
        } else if (title.equalsIgnoreCase("Lightspeed")) {
            activeCard = cardTierLightspeed;
            badgeResId = R.drawable.ic_lightspeed;
        } else {
            activeCard = cardTierKeystroke;
        }

        activeCard.setCardBackgroundColor(cardBg);
        activeCard.setStrokeColor(activeStroke);
        activeCard.setStrokeWidth(8);

        if (ivCurrentBadge != null) {
            ivCurrentBadge.setImageResource(badgeResId);
        }

        tvRangeKeystroke.setText("Lv. 1–10");
        tvRangeSprinter.setText("Lv. 11–20");
        tvRangeVelocity.setText("Lv. 21–30");
        tvRangeSupersonic.setText("Lv. 31–40");
        tvRangeLightspeed.setText("Lv. 40+");

        if (rankScrollView != null) {
            rankScrollView.post(new Runnable() {
                @Override
                public void run() {
                    if (!isAdded()) return;
                    if (activeCard.getWidth() == 0 || rankScrollView.getWidth() == 0) {
                        rankScrollView.postDelayed(this, 50);
                        return;
                    }
                    int cardCenter = activeCard.getLeft() + (activeCard.getWidth() / 2);
                    int scrollCenter = rankScrollView.getWidth() / 2;
                    int targetScrollX = cardCenter - scrollCenter;
                    rankScrollView.smoothScrollTo(targetScrollX, 0);
                }
            });
        }
    }

    private void showBadgeDialog(int imageResId, String title, String range, int color, String description) {
        if (!isAdded() || getContext() == null) return;

        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_badge_info, null);

        android.widget.ImageView badgeImage = dialogView.findViewById(R.id.dialogBadgeImage);
        TextView badgeTitle = dialogView.findViewById(R.id.dialogBadgeTitle);
        TextView badgeRange = dialogView.findViewById(R.id.dialogBadgeRange);
        TextView badgeDesc = dialogView.findViewById(R.id.dialogBadgeDescription);

        badgeImage.setImageResource(imageResId);
        badgeTitle.setText(title);
        badgeTitle.setTextColor(color);
        badgeRange.setText(range);
        badgeDesc.setText(description);

        new MaterialAlertDialogBuilder(getContext())
                .setView(dialogView)
                .setBackground(ContextCompat.getDrawable(getContext(), R.drawable.card_background))
                .create()
                .show();
    }
}