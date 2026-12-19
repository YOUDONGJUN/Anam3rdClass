import UIKit
import Capacitor
import AuthenticationServices
import WebKit

/// 앱 전용 네이티브 기능 (아이폰). 안드로이드는 AnamNativePlugin.kt, 웹 쪽은 src/lib/native.ts
///
/// - info: 앱 버전 · 이 빌드에서 푸시 · Apple 로그인을 쓸 수 있는지
///   (앱스토어 빌드만 AnamStoreBuild = true — 서명 없이 만든 설치 파일은 푸시 · Apple 로그인 권한이 없다)
/// - appleLogin: Apple 로 로그인 → identity token · authorization code (서버가 확인한다), 처음이면 이름
/// - setBackSwipe: 화면 왼쪽 끝을 밀어서 뒤로 가기 켜기 · 끄기 (언제 켜는지는 웹이 정한다 — src/lib/backNav.ts)
@objc(AnamNativePlugin)
public class AnamNativePlugin: CAPPlugin, CAPBridgedPlugin {
    public let identifier = "AnamNativePlugin"
    public let jsName = "AnamNative"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "info", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "appleLogin", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "setBackSwipe", returnType: CAPPluginReturnPromise),
    ]

    /// 지금 진행 중인 Apple 로그인 (끝나면 비운다)
    private var appleCall: CAPPluginCall?
    private var appleController: ASAuthorizationController?

    private var storeBuild: Bool {
        Bundle.main.object(forInfoDictionaryKey: "AnamStoreBuild") as? Bool ?? false
    }

    @objc func info(_ call: CAPPluginCall) {
        let bundle = Bundle.main
        let version = bundle.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let build = Int(bundle.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "") ?? 0
        call.resolve([
            "version": version,
            "build": build,
            "pushAvailable": storeBuild,
            "kakaoAvailable": false,
            "appleAvailable": storeBuild,
        ])
    }

    /// nonce: 웹이 만든 값의 SHA-256 (서버는 원래 값을 받아 토큰 안의 값과 맞춰 본다)
    @objc func appleLogin(_ call: CAPPluginCall) {
        guard let nonce = call.getString("nonce"), !nonce.isEmpty else {
            call.reject("Apple 로그인을 다시 시도해 주세요", "FAILED")
            return
        }
        DispatchQueue.main.async {
            if let previous = self.appleCall {
                previous.reject("Apple 로그인을 취소했어요", "CANCELLED")
            }
            let request = ASAuthorizationAppleIDProvider().createRequest()
            // 이름은 Apple 에서 받아 가입 화면에서 다시 묻지 않는다 (App Store 심사 4.0 — Apple 로그인 뒤 이름을 또 묻지 않기).
            // 이메일은 받지 않는다 — 원우 확인은 학교 메일 재학 인증으로 한다
            request.requestedScopes = [.fullName]
            request.nonce = nonce
            let controller = ASAuthorizationController(authorizationRequests: [request])
            controller.delegate = self
            controller.presentationContextProvider = self
            self.appleCall = call
            self.appleController = controller
            controller.performRequests()
        }
    }

    @objc func setBackSwipe(_ call: CAPPluginCall) {
        let enabled = call.getBool("enabled") ?? false
        DispatchQueue.main.async {
            (self.bridge?.viewController as? AnamBridgeViewController)?.setWebBackSwipe(enabled)
            call.resolve()
        }
    }

    private func finishApple() -> CAPPluginCall? {
        let call = appleCall
        appleCall = nil
        appleController = nil
        return call
    }
}

extension AnamNativePlugin: ASAuthorizationControllerDelegate, ASAuthorizationControllerPresentationContextProviding {
    public func authorizationController(controller: ASAuthorizationController,
                                        didCompleteWithAuthorization authorization: ASAuthorization) {
        guard let call = finishApple() else { return }
        guard let credential = authorization.credential as? ASAuthorizationAppleIDCredential,
              let tokenData = credential.identityToken,
              let identityToken = String(data: tokenData, encoding: .utf8) else {
            call.reject("Apple 로그인에 실패했어요. 다시 시도해 주세요", "FAILED")
            return
        }
        var result: [String: Any] = ["identityToken": identityToken]
        if let codeData = credential.authorizationCode, let code = String(data: codeData, encoding: .utf8) {
            result["authorizationCode"] = code
        }
        // 이름은 처음 로그인할 때만 온다
        if let given = credential.fullName?.givenName, !given.isEmpty {
            result["givenName"] = given
        }
        if let family = credential.fullName?.familyName, !family.isEmpty {
            result["familyName"] = family
        }
        call.resolve(result)
    }

    public func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        guard let call = finishApple() else { return }
        if let authError = error as? ASAuthorizationError, authError.code == .canceled {
            call.reject("Apple 로그인을 취소했어요", "CANCELLED")
        } else {
            call.reject("Apple 로그인에 실패했어요. 다시 시도해 주세요", "FAILED", error)
        }
    }

    public func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        bridge?.viewController?.view.window ?? ASPresentationAnchor()
    }
}

/// 앱 화면 (Capacitor). 위 플러그인을 등록한다 — SceneDelegate 가 이것으로 화면을 띄운다
class AnamBridgeViewController: CAPBridgeViewController {
    /// 웹이 정한 밀어서 뒤로 가기 (앞 화면이 있고 · 창이 닫혀 있고 · 쓰던 내용이 없고 · 탭 첫 화면이 아닐 때만 켠다)
    private var webAllowsBackSwipe = false
    private var urlObservation: NSKeyValueObservation?

    override open func capacitorDidLoad() {
        bridge?.registerPluginInstance(AnamNativePlugin())
        // 우리 주소가 아닌 화면(카카오 로그인 창)으로 넘어가면 밀어서 돌아올 수 있게 늘 켠다
        urlObservation = webView?.observe(\.url, options: [.new]) { [weak self] _, _ in
            DispatchQueue.main.async { self?.applyBackSwipe() }
        }
        applyBackSwipe()
    }

    func setWebBackSwipe(_ enabled: Bool) {
        webAllowsBackSwipe = enabled
        applyBackSwipe()
    }

    private func applyBackSwipe() {
        guard let webView = webView else { return }
        let host = webView.url?.host
        let onAppScreen = host == nil || host == bridge?.config.serverURL.host
        webView.allowsBackForwardNavigationGestures = onAppScreen ? webAllowsBackSwipe : true
    }
}
