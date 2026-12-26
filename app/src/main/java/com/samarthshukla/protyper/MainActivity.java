package com.samarthshukla.protyper;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.SpannableStringBuilder;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.interstitial.InterstitialAd;
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.remoteconfig.FirebaseRemoteConfig;
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings;

public class MainActivity extends AppCompatActivity {

    private static final int NOTIFICATION_PERMISSION_REQUEST_CODE = 101;
    private boolean doubleBackToExitPressedOnce = false;
    private Handler doubleBackHandler = new Handler();
    private BroadcastReceiver networkReceiver;
    private InterstitialAd interstitialAd;
    private com.google.android.gms.ads.AdView bannerAdView;
    private Handler bannerRefreshHandler = new Handler();
    private FirebaseAnalytics mFirebaseAnalytics;
    private long sessionStartTime;

    private TextView tvMainTitle;
    private Handler typeHandler = new Handler();
    private String targetText = "PRO TYPER";
    private int charIndex = 0;
    private boolean isDeleting = false;
    private boolean cursorVisible = true;
    private int pauseTicks = 0;

    // --- NEW: FRAGMENT ARCHITECTURE ---
    private Fragment homeFragment = new HomeFragment();
    private Fragment profileFragment = new ProfileFragment();
    private Fragment activeFragment = homeFragment;
    private FragmentManager fragmentManager = getSupportFragmentManager();

    // Track active tab for the 'Back' button & top-left login button
    private String currentTab = "HOME";

    // --- NEW: APP UPDATE VARIABLES ---
    private AppUpdateManager appUpdateManager;
    private static final int UPDATE_REQUEST_CODE = 100;

    private MaterialButton btnTopGoogleLogin;
    private FirebaseAuth.AuthStateListener authStateListener;
    // ----------------------------------

    // --- THE DIRECT NOTIFICATION LAUNCHER ---
    private final androidx.activity.result.ActivityResultLauncher<String> requestPermissionLauncher =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts.RequestPermission(), isGranted -> {
                if (isGranted) {
                    Toast.makeText(this, "Notifications Enabled!", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // ==========================================
        // FIREBASE SILENT AUTHENTICATION
        // ==========================================
        FirebaseAuth mAuth = FirebaseAuth.getInstance();
        FirebaseUser currentUser = mAuth.getCurrentUser();

        if (currentUser == null) {

            mAuth.signInAnonymously().addOnCompleteListener(this, task -> {

                if (task.isSuccessful() && mAuth.getCurrentUser() != null) {

                    String realFirebaseId = mAuth.getCurrentUser().getUid();

                    SharedPreferences prefs = getSharedPreferences(
                            "AppPrefs", MODE_PRIVATE
                    );

                    // Save the guest ID only if one doesn't already exist.
                    if (!prefs.contains("guest_id")) {
                        prefs.edit()
                                .putString("guest_id", realFirebaseId)
                                .apply();
                    }
                }
            });
        }
        // ==========================================

        checkForAppUpdate();
        DictionaryManager.getInstance().loadDataAsync(this);

        mFirebaseAnalytics = FirebaseAnalytics.getInstance(this);
        mFirebaseAnalytics.logEvent(FirebaseAnalytics.Event.APP_OPEN, null);

        loadInterstitialAd();
        startBannerAdRefresh();

        tvMainTitle = findViewById(R.id.tvMainTitle);

        // --- INTERCEPT NOTIFICATION CLICKS (THE SWITCHBOARD) ---
        String targetScreen = "HOME";

        if (getIntent() != null && getIntent().getExtras() != null) {
            if (getIntent().hasExtra("open_target")) {
                targetScreen = getIntent().getStringExtra("open_target");

                if ("HISTORY".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, HistoryActivity.class));
                } else if ("PARAGRAPH".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, ParagraphActivity.class));
                } else if ("MULTIPLAYER".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, MultiplayerLobbyActivity.class));
                } else if ("EASY_MODE".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, EasyModeActivity.class));
                } else if ("MEDIUM_MODE".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, MediumModeActivity.class));
                } else if ("HARD_MODE".equalsIgnoreCase(targetScreen)) {
                    startActivity(new Intent(this, HardModeActivity.class));
                }
            }
        }
        // ------------------------------------------------------------

        // --- SMART FRAGMENT INITIALIZATION ---
        if (savedInstanceState == null) {
            if ("PROFILE".equalsIgnoreCase(targetScreen)) {
                fragmentManager.beginTransaction().add(R.id.fragment_container, homeFragment, "HOME").hide(homeFragment).commit();
                fragmentManager.beginTransaction().add(R.id.fragment_container, profileFragment, "PROFILE").commit();
                activeFragment = profileFragment;
                currentTab = "PROFILE";
                tvMainTitle.setVisibility(View.GONE);
            } else {
                fragmentManager.beginTransaction().add(R.id.fragment_container, profileFragment, "PROFILE").hide(profileFragment).commit();
                fragmentManager.beginTransaction().add(R.id.fragment_container, homeFragment, "HOME").commit();
                activeFragment = homeFragment;
                currentTab = "HOME";
                tvMainTitle.setVisibility(View.VISIBLE);
            }

            checkAndShowNotificationPrimer();

        } else {
            homeFragment = fragmentManager.findFragmentByTag("HOME");
            profileFragment = fragmentManager.findFragmentByTag("PROFILE");

            currentTab = savedInstanceState.getString("CURRENT_TAB", "HOME");
            if (currentTab.equals("PROFILE")) {
                activeFragment = profileFragment;
                tvMainTitle.setVisibility(View.GONE);
            } else {
                activeFragment = homeFragment;
                tvMainTitle.setVisibility(View.VISIBLE);
            }
        }
        // ------------------------------------------

        setupBottomNavigation();
        setupTopLoginButton();
        setupThemeAndBackground();
        startTypewriterAnimation();

        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                String token = task.getResult();
                android.util.Log.d("FCM_TOKEN", "My Test Token: " + token);
            }
        });
    }

    // ==========================================
    // GOOGLE PLAY IN-APP UPDATE ENGINE WITH FIREBASE
    // ==========================================
    private void checkForAppUpdate() {
        FirebaseRemoteConfig mFirebaseRemoteConfig = FirebaseRemoteConfig.getInstance();
        FirebaseRemoteConfigSettings configSettings = new FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(3600)
                .build();
        mFirebaseRemoteConfig.setConfigSettingsAsync(configSettings);

        mFirebaseRemoteConfig.fetchAndActivate().addOnCompleteListener(this, task -> {
            long minimumRequiredVersion = mFirebaseRemoteConfig.getLong("minimum_required_version");
            long currentAppVersion = BuildConfig.VERSION_CODE;
            boolean isHighPriority = currentAppVersion < minimumRequiredVersion;

            appUpdateManager = AppUpdateManagerFactory.create(this);
            appUpdateManager.getAppUpdateInfo().addOnSuccessListener(appUpdateInfo -> {
                boolean isUpdateAvailable = appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE;

                if (isUpdateAvailable) {
                    try {
                        if (isHighPriority && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) {
                            appUpdateManager.startUpdateFlowForResult(
                                    appUpdateInfo,
                                    AppUpdateType.IMMEDIATE,
                                    this,
                                    UPDATE_REQUEST_CODE);
                        } else if (appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)) {
                            appUpdateManager.startUpdateFlowForResult(
                                    appUpdateInfo,
                                    AppUpdateType.FLEXIBLE,
                                    this,
                                    UPDATE_REQUEST_CODE);
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
        });
    }

    // ==========================================
    // TOP-LEFT GOOGLE SIGN-IN & CLOUD SYNC BUTTON
    // ==========================================
    private void setupTopLoginButton() {
        btnTopGoogleLogin = findViewById(R.id.btnTopGoogleLogin);
        if (btnTopGoogleLogin == null) return;

        // Keep top-left button below the Android status bar when no banner ad is loaded
        View bannerFrame = findViewById(R.id.bannerAdFrame);
        if (bannerFrame != null) {
            ViewCompat.setOnApplyWindowInsetsListener(bannerFrame, (v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars());
                v.setPadding(v.getPaddingLeft(), insets.top, v.getPaddingRight(), v.getPaddingBottom());
                return windowInsets;
            });
        }

        applySquishAnimation(btnTopGoogleLogin);
        updateTopLoginVisibility();

        // Automatically hide/show whenever auth state changes anywhere in the app
        authStateListener = firebaseAuth -> updateTopLoginVisibility();

        btnTopGoogleLogin.setOnClickListener(v -> showGoogleSyncDialog());
    }

    private void showGoogleSyncDialog() {

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_google_sync, null);

        MaterialButton btnSignIn =
                dialogView.findViewById(R.id.btnDialogGoogleSignIn);

        TextView btnNotNow =
                dialogView.findViewById(R.id.btnDialogNotNow);

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setView(dialogView)
                        .create();

        dialog.setOnShowListener(d -> {

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(
                        android.R.color.transparent
                );
            }

            // Dialog entrance animation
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

        btnSignIn.setOnClickListener(v -> {
            dialog.dismiss();
            startGoogleSignIn();
        });

        btnNotNow.setOnClickListener(v -> dialog.dismiss());

        applySquishAnimation(btnSignIn);

        dialog.show();
    }

    private void startGoogleSignIn() {
        if (btnTopGoogleLogin == null) return;
        btnTopGoogleLogin.setEnabled(false);
        btnTopGoogleLogin.setText("Syncing...");

        GoogleAuthHelper.signInWithGoogle(this, new GoogleAuthHelper.AuthCallback() {
            @Override
            public void onSuccess(FirebaseUser user, boolean restoredCloudData) {
                btnTopGoogleLogin.setEnabled(true);
                btnTopGoogleLogin.setText("Sync / Login");
                updateTopLoginVisibility();

                showSyncSuccessDialog(restoredCloudData);
            }

            @Override
            public void onFailure(String errorMessage) {
                btnTopGoogleLogin.setEnabled(true);
                btnTopGoogleLogin.setText("Sync / Login");
                Toast.makeText(MainActivity.this, "Sign-in cancelled or failed. Please Retry.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showSyncSuccessDialog(boolean restoredCloudData) {

        View dialogView = LayoutInflater.from(this)
                .inflate(R.layout.dialog_sync_success, null);

        TextView message =
                dialogView.findViewById(R.id.tvSyncSuccessMessage);

        MaterialButton done =
                dialogView.findViewById(R.id.btnSyncSuccessDone);

        message.setText(restoredCloudData
                ? "Welcome back! Your previous progress has been restored."
                : "Your progress is now safely backed up to Google.");

        androidx.appcompat.app.AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setView(dialogView)
                        .setCancelable(true)
                        .create();

        done.setOnClickListener(v -> dialog.dismiss());

        dialog.show();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(
                    android.R.color.transparent
            );
        }
    }


    public void updateTopLoginVisibility() {
        if (btnTopGoogleLogin == null) return;

        boolean shouldShow =
                !CloudSyncManager.isSignedIn()
                        && !"PROFILE".equals(currentTab);

        if (shouldShow) {

            if (btnTopGoogleLogin.getVisibility() != View.VISIBLE) {

                btnTopGoogleLogin.animate().cancel();

                btnTopGoogleLogin.setAlpha(0f);
                btnTopGoogleLogin.setTranslationY(-18f);
                btnTopGoogleLogin.setVisibility(View.VISIBLE);

                btnTopGoogleLogin.animate()
                        .alpha(1f)
                        .translationY(0f)
                        .setDuration(300)
                        .setInterpolator(
                                new android.view.animation.DecelerateInterpolator()
                        )
                        .start();
            }

        } else {

            if (btnTopGoogleLogin.getVisibility() == View.VISIBLE) {

                btnTopGoogleLogin.animate().cancel();

                btnTopGoogleLogin.animate()
                        .alpha(0f)
                        .translationY(-12f)
                        .setDuration(180)
                        .withEndAction(() -> {
                            btnTopGoogleLogin.setVisibility(View.GONE);
                            btnTopGoogleLogin.setAlpha(1f);
                            btnTopGoogleLogin.setTranslationY(0f);
                        })
                        .start();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);

        if (intent != null && intent.getExtras() != null && intent.hasExtra("open_target")) {
            String targetScreen = intent.getStringExtra("open_target");

            if ("HISTORY".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, HistoryActivity.class));
            } else if ("PARAGRAPH".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, ParagraphActivity.class));
            } else if ("MULTIPLAYER".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, MultiplayerLobbyActivity.class));
            } else if ("EASY_MODE".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, EasyModeActivity.class));
            } else if ("MEDIUM_MODE".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, MediumModeActivity.class));
            } else if ("HARD_MODE".equalsIgnoreCase(targetScreen)) {
                startActivity(new Intent(this, HardModeActivity.class));
            } else if ("PROFILE".equalsIgnoreCase(targetScreen)) {
                if (activeFragment != profileFragment) {
                    fragmentManager.beginTransaction().hide(activeFragment).show(profileFragment).commit();
                    activeFragment = profileFragment;
                    currentTab = "PROFILE";
                    if (tvMainTitle != null) tvMainTitle.setVisibility(View.GONE);
                    updateTopLoginVisibility();
                    setupBottomNavigation();
                }
            }
        }
    }

    private void setupBottomNavigation() {
        View tabHistory = findViewById(R.id.tabHistory);
        View tabHome = findViewById(R.id.tabHome);
        View tabProfile = findViewById(R.id.tabProfile);
        View navIndicator = findViewById(R.id.navIndicator);

        android.widget.ImageView iconHistory = findViewById(R.id.iconHistory);
        android.widget.ImageView iconHome = findViewById(R.id.iconHome);
        android.widget.ImageView iconProfile = findViewById(R.id.iconProfile);

        int colorSelected = android.graphics.Color.parseColor("#FFFFFF");
        int colorUnselected = android.graphics.Color.parseColor("#64B5F6");

        tabHome.post(() -> {
            int newPillWidth = tabHome.getWidth() - 48;

            android.view.ViewGroup.LayoutParams params = navIndicator.getLayoutParams();
            params.width = newPillWidth;
            navIndicator.setLayoutParams(params);

            float centerOffset;
            if (currentTab.equals("PROFILE")) {
                tvMainTitle.setVisibility(View.GONE);
                centerOffset = tabProfile.getX() + (tabProfile.getWidth() / 2f) - (newPillWidth / 2f);
                navIndicator.setX(centerOffset);
                iconProfile.setColorFilter(colorSelected);
                iconHome.setColorFilter(colorUnselected);
                iconHistory.setColorFilter(colorUnselected);
            } else {
                tvMainTitle.setVisibility(View.VISIBLE);
                centerOffset = tabHome.getX() + (tabHome.getWidth() / 2f) - (newPillWidth / 2f);
                navIndicator.setX(centerOffset);
                iconHome.setColorFilter(colorSelected);
                iconProfile.setColorFilter(colorUnselected);
                iconHistory.setColorFilter(colorUnselected);
            }
            updateTopLoginVisibility();
        });

        tabHome.setOnClickListener(v -> {
            if (activeFragment != homeFragment) {
                fragmentManager.beginTransaction()
                        .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                        .hide(activeFragment).show(homeFragment).commit();
                activeFragment = homeFragment;
            }
            currentTab = "HOME";
            tvMainTitle.setVisibility(View.VISIBLE);
            updateTopLoginVisibility();

            float targetX = tabHome.getX() + (tabHome.getWidth() / 2f) - (navIndicator.getWidth() / 2f);
            navIndicator.animate().cancel();
            navIndicator.animate().x(targetX).setDuration(300)
                    .setInterpolator(new android.view.animation.OvershootInterpolator()).start();

            iconHome.setColorFilter(colorSelected);
            iconProfile.setColorFilter(colorUnselected);

            iconHome.animate().scaleX(1.2f).scaleY(1.2f).setDuration(150).withEndAction(() ->
                    iconHome.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            ).start();
        });

        tabProfile.setOnClickListener(v -> {
            if (activeFragment != profileFragment) {
                fragmentManager.beginTransaction()
                        .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                        .hide(activeFragment).show(profileFragment).commit();
                activeFragment = profileFragment;
            }
            currentTab = "PROFILE";
            tvMainTitle.setVisibility(View.GONE);
            updateTopLoginVisibility();

            float targetX = tabProfile.getX() + (tabProfile.getWidth() / 2f) - (navIndicator.getWidth() / 2f);
            navIndicator.animate().cancel();
            navIndicator.animate().x(targetX).setDuration(300)
                    .setInterpolator(new android.view.animation.OvershootInterpolator()).start();

            iconProfile.setColorFilter(colorSelected);
            iconHome.setColorFilter(colorUnselected);

            iconProfile.animate().scaleX(1.2f).scaleY(1.2f).setDuration(150).withEndAction(() ->
                    iconProfile.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            ).start();
        });

        tabHistory.setOnClickListener(v -> {
            float targetX = tabHistory.getX() + (tabHistory.getWidth() / 2f) - (navIndicator.getWidth() / 2f);
            navIndicator.animate().cancel();
            navIndicator.animate().x(targetX).setDuration(300)
                    .setInterpolator(new android.view.animation.OvershootInterpolator()).start();

            iconHistory.setColorFilter(colorSelected);

            iconHistory.animate().scaleX(1.2f).scaleY(1.2f).setDuration(150).withEndAction(() ->
                    iconHistory.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            ).start();

            new Handler().postDelayed(() -> {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }, 200);
        });
    }

    private void setupThemeAndBackground() {
        int currentNightMode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        boolean isDarkMode = (currentNightMode == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        String[] bgColors;

        if (isDarkMode) {
            bgColors = new String[]{"#020C1B", "#0A192F", "#112240", "#233554"};
        } else {
            bgColors = new String[]{"#E3F2FD", "#BBDEFB", "#90CAF9", "#64B5F6"};
        }

        View rootLayout = findViewById(R.id.drawer_layout);
        startFullScreenGroovyWave(rootLayout, bgColors);
    }

    @Override
    protected void onResume() {
        super.onResume();
        sessionStartTime = System.currentTimeMillis();
        mFirebaseAnalytics.logEvent("session_start", null);
        checkInternetOnStart();

        if (appUpdateManager != null) {
            appUpdateManager.getAppUpdateInfo().addOnSuccessListener(appUpdateInfo -> {
                if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                    try {
                        appUpdateManager.startUpdateFlowForResult(
                                appUpdateInfo,
                                AppUpdateType.IMMEDIATE,
                                this,
                                UPDATE_REQUEST_CODE);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            });
        }

        networkReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!isInternetAvailable()) { showRetryInternetDialog(); }
            }
        };
        registerReceiver(networkReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
    }

    // ==========================================
    // AGGRESSIVE NOTIFICATION PRIMER
    // ==========================================
    private void checkAndShowNotificationPrimer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;
        }

        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return;
        }

        android.content.SharedPreferences prefs = getSharedPreferences("AppPrefs", MODE_PRIVATE);
        boolean hasAgreedToPrimer = prefs.getBoolean("has_agreed_to_notifications", false);
        long lastAskedTime = prefs.getLong("last_time_asked_notifications", 0);
        long threeDaysInMillis = 1L * 24 * 60 * 60 * 1000;

        if (!hasAgreedToPrimer) {
            if (System.currentTimeMillis() - lastAskedTime > threeDaysInMillis) {
                new Handler(android.os.Looper.getMainLooper()).postDelayed(this::showCustomNotificationDialog, 1000);
            }
        }
    }

    private void showCustomNotificationDialog() {
        if (isFinishing() || isDestroyed()) return;

        new MaterialAlertDialogBuilder(this)
                .setTitle("Stay in the Loop!")
                .setMessage("Enable notifications to know when you rank up or receive multiplayer challenges.")
                .setPositiveButton("Yes, turn them on", (dialog, which) -> {
                    getSharedPreferences("AppPrefs", MODE_PRIVATE).edit().putBoolean("has_agreed_to_notifications", true).apply();
                    requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS);
                })
                .setNegativeButton("Maybe Later", (dialog, which) -> {
                    getSharedPreferences("AppPrefs", MODE_PRIVATE).edit()
                            .putLong("last_time_asked_notifications", System.currentTimeMillis())
                            .apply();

                    dialog.dismiss();
                })
                .setCancelable(false)
                .show();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);

        if (hasFocus) {
            View navIndicator = findViewById(R.id.navIndicator);
            View tabHome = findViewById(R.id.tabHome);
            View tabProfile = findViewById(R.id.tabProfile);
            View tabHistory = findViewById(R.id.tabHistory);

            android.widget.ImageView iconHistory = findViewById(R.id.iconHistory);
            android.widget.ImageView iconHome = findViewById(R.id.iconHome);
            android.widget.ImageView iconProfile = findViewById(R.id.iconProfile);

            int colorSelected = android.graphics.Color.parseColor("#FFFFFF");
            int colorUnselected = android.graphics.Color.parseColor("#64B5F6");

            if (navIndicator != null && tabHome != null && tabHome.getWidth() > 0) {
                int newPillWidth = tabHome.getWidth() - 48;

                android.view.ViewGroup.LayoutParams params = navIndicator.getLayoutParams();
                if (params.width != newPillWidth) {
                    params.width = newPillWidth;
                    navIndicator.setLayoutParams(params);
                }

                float centerOffset;
                if ("PROFILE".equals(currentTab)) {
                    centerOffset = tabProfile.getX() + (tabProfile.getWidth() / 2f) - (newPillWidth / 2f);
                    iconProfile.setColorFilter(colorSelected);
                    iconHome.setColorFilter(colorUnselected);
                    iconHistory.setColorFilter(colorUnselected);
                    tvMainTitle.setVisibility(View.GONE);
                } else {
                    centerOffset = tabHome.getX() + (tabHome.getWidth() / 2f) - (newPillWidth / 2f);
                    iconHome.setColorFilter(colorSelected);
                    iconProfile.setColorFilter(colorUnselected);
                    iconHistory.setColorFilter(colorUnselected);
                    tvMainTitle.setVisibility(View.VISIBLE);
                }
                updateTopLoginVisibility();

                navIndicator.animate().cancel();
                navIndicator.setX(centerOffset);
            }
        }
    }

    // ==========================================
    // UTILITY METHODS DELEGATED TO FRAGMENTS
    // ==========================================

    @SuppressLint("ClickableViewAccessibility")
    public void applySquishAnimation(View view) {
        if (view == null) return;
        view.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f).setDuration(100).start();
                    break;
            }
            return false;
        });
    }

    public void showAdThenStart(Class<?> activity) {
        showAdThenStart(activity, null, null);
    }

    public void showAdThenStart(Class<?> activity, String practiceMode) {
        showAdThenStart(
                activity,
                practiceMode,
                PracticeSettingsActivity.EXTRA_MODE
        );
    }

    public void showAdThenStart(
            Class<?> activity,
            String practiceMode,
            String modeExtraKey
    ) {
        if (interstitialAd != null) {
            InterstitialAd adToShow = interstitialAd;
            interstitialAd = null;

            adToShow.setFullScreenContentCallback(
                    new FullScreenContentCallback() {
                        @Override
                        public void onAdDismissedFullScreenContent() {
                            loadInterstitialAd();
                            startActivity(buildStartIntent(activity, practiceMode, modeExtraKey));
                        }

                        @Override
                        public void onAdFailedToShowFullScreenContent(com.google.android.gms.ads.AdError adError) {
                            loadInterstitialAd();
                            startActivity(buildStartIntent(activity, practiceMode, modeExtraKey));
                        }
                    }
            );

            adToShow.show(MainActivity.this);
        } else {
            startActivity(buildStartIntent(activity, practiceMode, modeExtraKey));
        }
    }

    private Intent buildStartIntent(Class<?> activity, String practiceMode, String modeExtraKey) {
        Intent intent = new Intent(MainActivity.this, activity);
        if (practiceMode != null && modeExtraKey != null) {
            intent.putExtra(modeExtraKey, practiceMode);
        }
        return intent;
    }

    private Intent buildStartIntent(Class<?> activity, String practiceMode) {
        Intent intent = new Intent(MainActivity.this, activity);
        if (practiceMode != null) {
            intent.putExtra(PracticeSettingsActivity.EXTRA_MODE, practiceMode);
        }
        return intent;
    }

    public void showHowToPlayPopup() {
        View popupView = LayoutInflater.from(this).inflate(R.layout.layout_how_to_play_popup, null);
        final androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(popupView)
                .create();
        dialog.setCanceledOnTouchOutside(true);

        TextView tvHeading = popupView.findViewById(R.id.tvHeadingPopup);
        View buttonContainer = popupView.findViewById(R.id.buttonContainer);
        TextView tvInstruction = popupView.findViewById(R.id.tvInstructionPopup);
        MaterialButton btnSingleWord = popupView.findViewById(R.id.btnSingleWordPopup);
        MaterialButton btnParagraph = popupView.findViewById(R.id.btnParagraphPopup);
        MaterialButton btnMultiplayer = popupView.findViewById(R.id.btnMultiplayerPopup);
        MaterialButton btnXpSystem = popupView.findViewById(R.id.btnXpSystemPopup);

        tvHeading.setText("How To Play");

        btnSingleWord.setOnClickListener(view -> {
            String instruction = "SINGLE WORD MODE:\n\n1. Choose Easy, Medium, or Hard difficulty.\n2. Type the displayed word correctly before the timer runs out.\n3. Earn 1 point per word.\n4. Survive as long as you can to set a high score!";
            tvInstruction.setText(instruction);
            buttonContainer.setVisibility(View.GONE);
        });

        btnParagraph.setOnClickListener(view -> {
            String instruction = "PARAGRAPH MODE:\n\n1. A full paragraph will be displayed.\n2. Type the text exactly as shown, matching case and punctuation.\n3. Your Accuracy and Words Per Minute (WPM) will be calculated at the end.";
            tvInstruction.setText(instruction);
            buttonContainer.setVisibility(View.GONE);
        });

        btnMultiplayer.setOnClickListener(view -> {
            String instruction = "MULTIPLAYER ARENA:\n\n1. Match up against another player in real-time.\n2. Both players type the same paragraph.\n3. Keep an eye on the progress bars to see who is leading!\n4. The first to finish with the highest accuracy wins.";
            tvInstruction.setText(instruction);
            buttonContainer.setVisibility(View.GONE);
        });

        btnXpSystem.setOnClickListener(view -> {
            String instruction = "<b>XP & LEVELING SYSTEM:</b><br><br>" +
                    "1. Play games to earn Base XP (Harder modes reward more XP).<br>" +
                    "2. Watch ads to earn extra 10 XP.<br>" +
                    "3. Fill your XP bar to Level Up and show off your typing rank!<br>" +
                    "4. Visit our <a href=\"https://pro-typer.vercel.app/#ranksandxp\">website</a> for more information on this.";
            setInAppHtmlLink(instruction, tvInstruction);
            buttonContainer.setVisibility(View.GONE);
        });

        dialog.show();
    }

    private void setInAppHtmlLink(String htmlText, android.widget.TextView textView) {
        CharSequence sequence = androidx.core.text.HtmlCompat.fromHtml(htmlText, androidx.core.text.HtmlCompat.FROM_HTML_MODE_LEGACY);
        SpannableStringBuilder spannableBuilder = new SpannableStringBuilder(sequence);
        URLSpan[] urls = spannableBuilder.getSpans(0, sequence.length(), URLSpan.class);

        for (URLSpan span : urls) {
            int start = spannableBuilder.getSpanStart(span);
            int end = spannableBuilder.getSpanEnd(span);
            int flags = spannableBuilder.getSpanFlags(span);

            ClickableSpan customClickableSpan = new ClickableSpan() {
                @Override
                public void onClick(View view) {
                    openInAppBrowser(span.getURL());
                }
            };

            spannableBuilder.removeSpan(span);
            spannableBuilder.setSpan(customClickableSpan, start, end, flags);
        }

        textView.setText(spannableBuilder);
        textView.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
    }

    private void openInAppBrowser(String url) {
        androidx.browser.customtabs.CustomTabsIntent customTabsIntent = new androidx.browser.customtabs.CustomTabsIntent.Builder().build();
        customTabsIntent.launchUrl(this, Uri.parse(url));
    }

    // ==========================================
    // ANIMATION ENGINES
    // ==========================================

    private void startTypewriterAnimation() {
        if (tvMainTitle == null) return;
        typeHandler.post(new Runnable() {
            @Override
            public void run() {
                int delay = 150;
                if (!isDeleting) {
                    if (charIndex < targetText.length()) {
                        charIndex++; cursorVisible = true; delay = 150;
                    } else {
                        if (pauseTicks < 6) {
                            pauseTicks++; cursorVisible = !cursorVisible; delay = 500;
                        } else {
                            pauseTicks = 0; isDeleting = true; cursorVisible = true; delay = 150;
                        }
                    }
                } else {
                    if (charIndex > 0) {
                        charIndex--; cursorVisible = true; delay = 50;
                    } else {
                        if (pauseTicks < 2) {
                            pauseTicks++; cursorVisible = !cursorVisible; delay = 500;
                        } else {
                            pauseTicks = 0; isDeleting = false; cursorVisible = true; delay = 150;
                        }
                    }
                }

                String displayText = targetText.substring(0, charIndex);
                if (cursorVisible) { displayText += "|"; }
                else if (displayText.isEmpty()) { displayText = " "; }

                tvMainTitle.setText(displayText);
                typeHandler.postDelayed(this, delay);
            }
        });
    }

    private void startFullScreenGroovyWave(View backgroundView, String[] hexColors) {
        if (backgroundView == null || hexColors.length < 3) return;

        class GroovyBackgroundDrawable extends android.graphics.drawable.Drawable {
            private android.graphics.Paint[] paints;
            private android.graphics.Path path = new android.graphics.Path();
            private float timeOffset = 0f;

            public GroovyBackgroundDrawable() {
                paints = new android.graphics.Paint[hexColors.length];
                for (int i = 0; i < hexColors.length; i++) {
                    paints[i] = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    paints[i].setColor(android.graphics.Color.parseColor(hexColors[i]));
                    paints[i].setStyle(android.graphics.Paint.Style.FILL);
                }
            }

            @Override
            public void draw(@NonNull android.graphics.Canvas canvas) {
                android.graphics.Rect bounds = getBounds();
                float width = bounds.width(); float height = bounds.height();
                canvas.drawRect(bounds, paints[0]);

                for (int i = 1; i < paints.length; i++) {
                    path.reset(); path.moveTo(0, height); path.lineTo(0, height * 0.1f);
                    float amplitude = height * 0.12f;
                    float frequency = (float) (Math.PI / width) * 1.2f;
                    float speedModifier = i * 0.7f; float phaseShift = timeOffset * speedModifier;
                    float verticalOffset = (height * 0.22f) * i;

                    for (float x = 0; x <= width + 30; x += 30) {
                        float y = (float) Math.sin((x * frequency) + phaseShift) * amplitude + verticalOffset;
                        path.lineTo(x, y);
                    }
                    path.lineTo(width, height); path.close();
                    canvas.drawPath(path, paints[i]);
                }
            }
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(android.graphics.ColorFilter colorFilter) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
            public void updateTime(float time) { this.timeOffset = time; invalidateSelf(); }
        }

        GroovyBackgroundDrawable waveDrawable = new GroovyBackgroundDrawable();
        backgroundView.setBackground(waveDrawable);
        backgroundView.post(() -> {
            android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, (float) (Math.PI * 100));
            animator.setDuration(200000); animator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            animator.addUpdateListener(anim -> waveDrawable.updateTime((float) anim.getAnimatedValue()));
            animator.start();
        });
    }

    // ==========================================
    // LIFECYCLE & BACKGROUND MAINTENANCE
    // ==========================================

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (typeHandler != null) { typeHandler.removeCallbacksAndMessages(null); }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (networkReceiver != null) { unregisterReceiver(networkReceiver); }
        long sessionDuration = System.currentTimeMillis() - sessionStartTime;
        Bundle bundle = new Bundle(); bundle.putLong("session_duration_ms", sessionDuration);
        mFirebaseAnalytics.logEvent("session_end", bundle);
    }

    @Override
    public void onBackPressed() {
        if (doubleBackToExitPressedOnce) { showAdThenFinish(); return; }
        doubleBackToExitPressedOnce = true;
        Toast.makeText(this, "Press back again to exit.", Toast.LENGTH_SHORT).show();
        doubleBackHandler.postDelayed(() -> doubleBackToExitPressedOnce = false, 2000);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("CURRENT_TAB", currentTab);
    }

    private void checkInternetOnStart() { if (!isInternetAvailable()) { showRetryInternetDialog(); } }
    private boolean isInternetAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm != null) { NetworkInfo netInfo = cm.getActiveNetworkInfo(); return netInfo != null && netInfo.isConnected(); }
        return false;
    }
    private void showRetryInternetDialog() {
        new MaterialAlertDialogBuilder(this).setTitle("Whoops!!").setMessage("It seems you're offline. Check your internet connection and try again!")
                .setCancelable(false).setPositiveButton("Retry", (dialog, which) -> {
                    if (isInternetAvailable()) { restartActivity(); } else { showRetryInternetDialog(); }
                }).show();
    }
    private void showConfirmExitDialog() {
        new MaterialAlertDialogBuilder(this).setTitle("Exit").setMessage("You're about to leave. Do you really want to exit?")
                .setCancelable(false).setPositiveButton("Yes", (dialog, which) -> showAdThenFinish()).setNegativeButton("No", (dialog, which) -> dialog.dismiss()).show();
    }

    private void loadInterstitialAd() {
        InterstitialAd.load(this, getString(R.string.Interstitial), new AdRequest.Builder().build(), new InterstitialAdLoadCallback() {
            @Override public void onAdLoaded(InterstitialAd ad) { interstitialAd = ad; }
            @Override public void onAdFailedToLoad(LoadAdError adError) { interstitialAd = null; new Handler().postDelayed(MainActivity.this::loadInterstitialAd, 30000); }
        });
    }

    private void startBannerAdRefresh() {
        Runnable bannerRefreshRunnable = new Runnable() {
            @Override public void run() {
                if (bannerAdView != null) { bannerAdView.loadAd(new AdRequest.Builder().build()); }
                bannerRefreshHandler.postDelayed(this, 45000);
            }
        };
        bannerRefreshHandler.post(bannerRefreshRunnable);
    }

    private void showAdThenFinish() {
        if (interstitialAd != null) {
            InterstitialAd adToShow = interstitialAd; interstitialAd = null;
            adToShow.setFullScreenContentCallback(new FullScreenContentCallback() {
                @Override public void onAdDismissedFullScreenContent() { finish(); }
                @Override public void onAdFailedToShowFullScreenContent(com.google.android.gms.ads.AdError adError) { finish(); }
            });
            adToShow.show(MainActivity.this);
        } else { finish(); }
    }

    private void restartActivity() {
        Intent intent = new Intent(MainActivity.this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent); finish();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (authStateListener != null) {
            FirebaseAuth.getInstance().addAuthStateListener(authStateListener);
        }
        updateTopLoginVisibility();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (authStateListener != null) {
            FirebaseAuth.getInstance().removeAuthStateListener(authStateListener);
        }
    }
}