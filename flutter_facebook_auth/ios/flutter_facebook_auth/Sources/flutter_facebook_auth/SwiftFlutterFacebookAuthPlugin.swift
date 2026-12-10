import Flutter
import UIKit

import FBSDKCoreKit


@objc(FlutterFacebookAuthPlugin)
public class SwiftFlutterFacebookAuthPlugin: NSObject, FlutterPlugin, FlutterSceneLifeCycleDelegate {
    let facebookAuth = FacebookAuth()

    public static func register(with registrar: FlutterPluginRegistrar) {
        let channel = FlutterMethodChannel(name: "app.meedu/flutter_facebook_auth", binaryMessenger: registrar.messenger())
        let instance = SwiftFlutterFacebookAuthPlugin()
        registrar.addMethodCallDelegate(instance, channel: channel)
        registrar.addApplicationDelegate(instance)
        registrar.addSceneDelegate(instance)
    }

    /// An absent key means the SDK starts at launch, so apps that do not set
    /// `FacebookAutoInitEnabled` keep the previous behavior. Only an explicit
    /// false defers initialization until `login`.
    private static var autoInitEnabled: Bool {
        Bundle.main.object(forInfoDictionaryKey: "FacebookAutoInitEnabled") as? Bool ?? true
    }
    
    public func handle(_ call: FlutterMethodCall, result: @escaping FlutterResult) {
        self.facebookAuth.handle(call, result: result)
    }

    
    
    /// START ALLOW HANDLE NATIVE FACEBOOK APP
    public func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [AnyHashable : Any] = [:]) -> Bool {
        // Runs on every launch, because Flutter replays it to plugins
        // registered after launch. Returning before the SDK call is what
        // keeps the SDK uninitialized until `login`.
        guard Self.autoInitEnabled else {
            return true
        }

        var options = [UIApplication.LaunchOptionsKey: Any]()
        for (k, value) in launchOptions {
            let key = k as! UIApplication.LaunchOptionsKey
            options[key] = value
        }
        ApplicationDelegate.shared.application(application,didFinishLaunchingWithOptions: options)
        FacebookAuth.isSdkInitialized = true
        return true
    }
    
    public func application( _ app: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey : Any] = [:] ) -> Bool {
        // An App Link URL reaching the SDK before initialization throws in
        // DEBUG (`validateConfiguration`).
        guard FacebookAuth.isSdkInitialized else { return false }
        let processed = ApplicationDelegate.shared.application(
            app, open: url,
            sourceApplication: options[UIApplication.OpenURLOptionsKey.sourceApplication] as? String,
            annotation: options[UIApplication.OpenURLOptionsKey.annotation])
        return processed;
    }

    // Scene lifecycle equivalent of `application(_:open:options:)`. iOS 13+
    // routes URL openings (including the native Facebook app callback via the
    // fb<APP_ID>:// scheme) here when UIApplicationSceneManifest is enabled.
    public func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) -> Bool {
        guard FacebookAuth.isSdkInitialized else { return false }
        return URLContexts.contains { context in
            guard context.url.scheme?.hasPrefix("fb") == true else { return false }
            
            return ApplicationDelegate.shared.application(
                UIApplication.shared,
                open: context.url,
                sourceApplication: context.options.sourceApplication,
                annotation: context.options.annotation
            )
        }
    }
    /// END ALLOW HANDLE NATIVE FACEBOOK APP
}
