package com.samarthshukla.protyper;

import android.app.Activity;
import android.os.CancellationSignal;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

public class GoogleAuthHelper {

    public interface AuthCallback {
        void onSuccess(FirebaseUser user, boolean restoredCloudData);
        void onFailure(String errorMessage);
    }

    public static void signInWithGoogle(Activity activity, AuthCallback callback) {
        CredentialManager credentialManager = CredentialManager.create(activity);

        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false) // Show all Google accounts on device
                .setServerClientId(activity.getString(R.string.default_web_client_id))
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        credentialManager.getCredentialAsync(
                activity,
                request,
                new CancellationSignal(),
                ContextCompat.getMainExecutor(activity),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        Credential credential = result.getCredential();
                        if (credential instanceof CustomCredential
                                && credential.getType().equals(GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)) {
                            try {
                                GoogleIdTokenCredential googleCred = GoogleIdTokenCredential.createFrom(credential.getData());
                                exchangeTokenWithFirebase(activity, googleCred.getIdToken(), callback);
                            } catch (Exception e) {
                                callback.onFailure("Failed to parse Google token: " + e.getMessage());
                            }
                        } else {
                            callback.onFailure("Unsupported credential type.");
                        }
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {

                        Log.e("GoogleAuthHelper",
                                "Credential Manager Error: " + e.getMessage(), e);

                        if (e instanceof NoCredentialException) {

                            // Fallback to Google's dedicated Sign in with Google button flow
                            GetSignInWithGoogleOption signInOption =
                                    new GetSignInWithGoogleOption.Builder(
                                            activity.getString(R.string.default_web_client_id)
                                    ).build();

                            GetCredentialRequest fallbackRequest =
                                    new GetCredentialRequest.Builder()
                                            .addCredentialOption(signInOption)
                                            .build();

                            credentialManager.getCredentialAsync(
                                    activity,
                                    fallbackRequest,
                                    new CancellationSignal(),
                                    ContextCompat.getMainExecutor(activity),
                                    new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {

                                        @Override
                                        public void onResult(GetCredentialResponse result) {
                                            handleGoogleCredential(activity, result, callback);
                                        }

                                        @Override
                                        public void onError(@NonNull GetCredentialException fallbackError) {
                                            Log.e("GoogleAuthHelper",
                                                    "Google button flow failed: "
                                                            + fallbackError.getMessage(),
                                                    fallbackError);

                                            callback.onFailure(
                                                    "Google sign-in failed. Please try again."
                                            );
                                        }
                                    }
                            );

                        } else {
                            callback.onFailure(e.getMessage() != null
                                    ? e.getMessage()
                                    : "Google sign-in failed.");
                        }
                    }
                }
        );
    }

    private static void handleGoogleCredential(
            Activity activity,
            GetCredentialResponse result,
            AuthCallback callback
    ) {
        Credential credential = result.getCredential();

        if (credential instanceof CustomCredential
                && credential.getType().equals(
                GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)) {

            try {
                GoogleIdTokenCredential googleCred =
                        GoogleIdTokenCredential.createFrom(
                                credential.getData()
                        );

                exchangeTokenWithFirebase(
                        activity,
                        googleCred.getIdToken(),
                        callback
                );

            } catch (Exception e) {
                callback.onFailure(
                        "Failed to parse Google token: " + e.getMessage()
                );
            }

        } else {
            callback.onFailure("Unsupported credential type.");
        }
    }


    private static void exchangeTokenWithFirebase(
            Activity activity,
            String idToken,
            AuthCallback callback
    ) {
        AuthCredential credential =
                GoogleAuthProvider.getCredential(idToken, null);

        FirebaseAuth.getInstance()
                .signInWithCredential(credential)
                .addOnCompleteListener(activity, task -> {
                    if (task.isSuccessful()) {

                        FirebaseUser user =
                                FirebaseAuth.getInstance().getCurrentUser();

                        if (user == null) {
                            callback.onFailure(
                                    "Firebase user not found after sign-in."
                            );
                            return;
                        }

                        boolean isNewGoogleAccount =
                                task.getResult() != null
                                        && task.getResult().getAdditionalUserInfo() != null
                                        && task.getResult().getAdditionalUserInfo().isNewUser();

                        CloudSyncManager.syncOnLogin(
                                activity,
                                isNewGoogleAccount,
                                new CloudSyncManager.SyncCallback() {

                                    @Override
                                    public void onSyncSuccess(
                                            boolean restoredFromCloud
                                    ) {
                                        callback.onSuccess(
                                                user,
                                                restoredFromCloud
                                        );
                                    }

                                    @Override
                                    public void onSyncError(String message) {
                                        callback.onFailure(
                                                "Cloud sync failed: " + message
                                        );
                                    }
                                }
                        );

                    } else {

                        String err = task.getException() != null
                                ? task.getException().getMessage()
                                : "Firebase authentication failed.";

                        callback.onFailure(err);
                    }
                });
    }

    public static void signOut(Activity activity, Runnable onComplete) {

        // Sign out from Firebase immediately
        FirebaseAuth.getInstance().signOut();

        // Refresh the app UI immediately
        if (onComplete != null) {
            onComplete.run();
        }

        // Clear the saved Google credential separately
        try {
            CredentialManager credentialManager = CredentialManager.create(activity);

            credentialManager.clearCredentialStateAsync(
                    new ClearCredentialStateRequest(),
                    new CancellationSignal(),
                    ContextCompat.getMainExecutor(activity),
                    new CredentialManagerCallback<Void, androidx.credentials.exceptions.ClearCredentialException>() {
                        @Override
                        public void onResult(Void result) {
                        }

                        @Override
                        public void onError(@NonNull androidx.credentials.exceptions.ClearCredentialException e) {
                        }
                    }
            );

        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}