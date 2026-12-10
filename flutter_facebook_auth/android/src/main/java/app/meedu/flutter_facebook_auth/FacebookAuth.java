package app.meedu.flutter_facebook_auth;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;

import com.facebook.AccessToken;
import com.facebook.AuthenticationToken;
import com.facebook.CallbackManager;
import com.facebook.FacebookSdk;
import com.facebook.GraphRequest;
import com.facebook.GraphResponse;
import com.facebook.LoginStatusCallback;
import com.facebook.login.LoginBehavior;
import com.facebook.login.LoginConfiguration;
import com.facebook.login.LoginManager;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import io.flutter.plugin.common.MethodChannel;

public class FacebookAuth {
  private LoginManager loginManager;
  private final CallbackManager callbackManager;
  FacebookLoginResultDelegate resultDelegate;
  private Context applicationContext;
  private String requestedLoginBehavior;

  FacebookAuth() {
    // CallbackManager does not touch the SDK. LoginManager does, so it is
    // created on the first login or expressLogin, after initialization.
    callbackManager = CallbackManager.Factory.create();
    resultDelegate = new FacebookLoginResultDelegate(callbackManager);
  }

  void setApplicationContext(Context applicationContext) {
    this.applicationContext = applicationContext;
  }

  /**
   * makes an login request using the facebook sdk
   *
   * @param activity the android activity to handle onActivityResult event
   * @param permissions list of permissions
   * @param nonce optional nonce used to request an OIDC id token (AuthenticationToken)
   * @param result flutter method channel result to send the response to the client
   */
  void login(Activity activity, List<String> permissions, String nonce, MethodChannel.Result result) {
    if (!ensureSdkInitialized(result)) {
      return;
    }
    final LoginManager manager = ensureLoginManager();
    applyLoginBehavior(manager, requestedLoginBehavior);

    final boolean hasPreviousSession = AccessToken.getCurrentAccessToken() != null;
    if (hasPreviousSession) {
      manager.logOut();
    }
    final boolean isOk = resultDelegate.setPendingResult(result);
    if (isOk) {
      if (nonce != null && !nonce.isEmpty()) {
        LoginConfiguration configuration = new LoginConfiguration(permissions, nonce);
        manager.logIn(activity, configuration);
      } else {
        manager.logIn(activity, permissions);
      }
    }
  }

  /**
   * set the login behavior to use native app, webview, dialogs, etc
   *
   * @param behavior string that defines the ui type for login
   */
  public void setLoginBehavior(String behavior) {
    // Applied after the SDK is initialized and the manager exists. Calling
    // LoginManager before that can reach an uninitialized SDK.
    requestedLoginBehavior = behavior;
  }

  /**
   * Gets current access token, if one exists
   *
   * @param result flutter method channel result to send the response to the client
   */
  public void getAccessToken(MethodChannel.Result result) {
    if (!FacebookSdk.isInitialized()) {
      result.success(null);
      return;
    }
    AccessToken accessToken = AccessToken.getCurrentAccessToken();
    boolean isLoggedIn = accessToken != null && !accessToken.isExpired();
    if (isLoggedIn) {
      HashMap<String, Object> data = getAccessToken(AccessToken.getCurrentAccessToken());
      result.success(data);
    } else {
      result.success(null);
    }
  }

  /**
   * close the current facebook session
   *
   * @param result flutter method channel result to send the response to the client
   */
  void logOut(MethodChannel.Result result) {
    if (!FacebookSdk.isInitialized()) {
      result.success(null);
      return;
    }
    final boolean hasPreviousSession = AccessToken.getCurrentAccessToken() != null;
    if (hasPreviousSession) {
      ensureLoginManager().logOut();
    }
    result.success(null);
  }

  /**
   * Enable Express Login
   *
   * @param activity
   * @param result flutter method channel result to send the response to the client
   */
  void expressLogin(Activity activity, final MethodChannel.Result result) {
    if (!ensureSdkInitialized(result)) {
      return;
    }
    ensureLoginManager()
        .retrieveLoginStatus(
            activity,
            new LoginStatusCallback() {
              @Override
              public void onCompleted(AccessToken accessToken) {
                // User was previously logged in, can log them in directly here.
                // If this callback is called, a popup notification appears that says
                // "Logged in as <User Name>"
                HashMap<String, Object> data = getAccessToken(accessToken);
                result.success(data);
              }

              @Override
              public void onFailure() {
                // No access token could be retrieved for the user
                result.error("CANCELLED", "User has cancelled login with facebook", null);
              }

              @Override
              public void onError(Exception e) {
                // An error occurred
                result.error("FAILED", e.getMessage(), null);
              }
            });
  }

  /**
   * Get the facebook user data
   *
   * @param fields string of fields like "name,email,picture"
   * @param result flutter method channel result to send the response to the client
   */
  public void getUserData(String fields, final MethodChannel.Result result) {
    if (!FacebookSdk.isInitialized()) {
      result.error(
          "sdk_not_initialized",
          "The Facebook SDK has not been initialized.",
          null);
      return;
    }
    GraphRequest request =
        GraphRequest.newMeRequest(
            AccessToken.getCurrentAccessToken(),
            new GraphRequest.GraphJSONObjectCallback() {
              @Override
              public void onCompleted(JSONObject object, GraphResponse response) {
                try {
                  result.success(object.toString());
                } catch (Exception e) {
                  result.error("FAILED", e.getMessage(), null);
                }
              }
            });
    Bundle parameters = new Bundle();
    parameters.putString("fields", fields);
    request.setParameters(parameters);
    request.executeAsync();
  }

  /**
   * @param accessToken an instance of Facebook SDK AccessToken
   * @return a HashMap data
   */
  static HashMap<String, Object> getAccessToken(final AccessToken accessToken) {
    final HashMap<String, Object> map = new HashMap<>();
    map.put("token", accessToken.getToken());
    map.put("userId", accessToken.getUserId());
    map.put("expires", accessToken.getExpires().getTime());
    map.put("applicationId", accessToken.getApplicationId());
    map.put("lastRefresh", accessToken.getLastRefresh().getTime());
    map.put("isExpired", accessToken.isExpired());
    map.put("grantedPermissions", new ArrayList<>(accessToken.getPermissions()));
    map.put("declinedPermissions", new ArrayList<>(accessToken.getDeclinedPermissions()));
    map.put("dataAccessExpirationTime", accessToken.getDataAccessExpirationTime().getTime());
    final AuthenticationToken authenticationToken = AuthenticationToken.getCurrentAuthenticationToken();
    if (authenticationToken != null) {
      map.put("authenticationToken", authenticationToken.getToken());
    }
    return map;
  }

  // `sdkInitialize` is deprecated only because the SDK normally calls it itself
  // from FacebookInitProvider. It is the supported way to initialize manually
  // when that provider has been removed.
  @SuppressWarnings("deprecation")
  private boolean ensureSdkInitialized(MethodChannel.Result result) {
    if (!FacebookSdk.isInitialized()) {
      if (applicationContext == null) {
        result.error(
            "FAILED",
            "could not initialize the SDK: Android context is missing",
            null);
        return false;
      }
      try {
        FacebookSdk.sdkInitialize(applicationContext);
      } catch (Exception e) {
        // sdkInitialize marks the SDK initialized before its last steps, so a
        // late failure can leave a usable SDK. Only a still-uninitialized SDK
        // is an error.
        if (!FacebookSdk.isInitialized()) {
          result.error("FAILED", e.getMessage(), null);
          return false;
        }
      }
    }

    // Do not call FacebookSdk.setAutoInitEnabled(true). That flag is persisted
    // and UserSettingsManager prefers the stored value over the manifest, so
    // one login would turn auto-init back on for every later launch.
    FacebookSdk.fullyInitialize();
    return true;
  }

  private LoginManager ensureLoginManager() {
    if (loginManager == null) {
      loginManager = LoginManager.getInstance();
      loginManager.registerCallback(callbackManager, resultDelegate);
    }
    return loginManager;
  }

  private static void applyLoginBehavior(LoginManager manager, String behavior) {
    if (behavior == null) {
      behavior = "NATIVE_WITH_FALLBACK";
    }
    LoginBehavior loginBehavior;
    switch (behavior) {
      case "NATIVE_ONLY":
        loginBehavior = LoginBehavior.NATIVE_ONLY;
        break;
      case "KATANA_ONLY":
        loginBehavior = LoginBehavior.KATANA_ONLY;
        break;
      case "DIALOG_ONLY":
        loginBehavior = LoginBehavior.DIALOG_ONLY;
        break;
      case "DEVICE_AUTH":
        loginBehavior = LoginBehavior.DEVICE_AUTH;
        break;
      case "WEB_ONLY":
        loginBehavior = LoginBehavior.WEB_ONLY;
        break;

      default:
        loginBehavior = LoginBehavior.NATIVE_WITH_FALLBACK;
    }

    manager.setLoginBehavior(loginBehavior);
  }
}
