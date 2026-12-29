import UIKit
import UserNotifications
import LirelleKit

private let downloadWifiWaitCategoryId = "DOWNLOAD_WIFI_WAIT"
private let downloadNowActionId = "DOWNLOAD_NOW"
private let downloadProfileIdKey = "profileId"

final class LirelleAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        registerDownloadNotificationCategories(center: center)
        IosWatchConnectivityAdapter.shared.registerAndActivate()
        return true
    }

    func application(
        _ application: UIApplication,
        handleEventsForBackgroundURLSession identifier: String,
        completionHandler: @escaping () -> Void
    ) {
        MainViewControllerKt.handleBackgroundUrlSessionEvents(
            identifier: identifier,
            completionHandler: completionHandler
        )
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.list])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let profileId = response.notification.request.content.userInfo[downloadProfileIdKey] as? String ?? ""
        switch response.actionIdentifier {
        case downloadNowActionId:
            MainViewControllerKt.handleDownloadNowAction(profileId: profileId, completion: completionHandler)
            return
        case UNNotificationDefaultActionIdentifier:
            MainViewControllerKt.handleOpenDownloadsFromNotification(profileId: profileId)
        default:
            break
        }
        completionHandler()
    }

    private func registerDownloadNotificationCategories(center: UNUserNotificationCenter) {
        let downloadNowTitle = NSLocalizedString(
            "downloads_notification_now",
            value: "Download now",
            comment: "Action on the Wi-Fi wait download notification"
        )
        let downloadNowAction = UNNotificationAction(
            identifier: downloadNowActionId,
            title: downloadNowTitle,
            options: []
        )
        let wifiWaitCategory = UNNotificationCategory(
            identifier: downloadWifiWaitCategoryId,
            actions: [downloadNowAction],
            intentIdentifiers: [],
            options: []
        )
        center.setNotificationCategories([wifiWaitCategory])
    }
}
