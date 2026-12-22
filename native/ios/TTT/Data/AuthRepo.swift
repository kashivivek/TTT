import AuthenticationServices
import CryptoKit
import Foundation
import Supabase

/// Sign-in flows, matching src/components/AuthProvider.tsx on the web and AuthRepo.kt on Android.
enum AuthRepo {
    private static var auth: AuthClient { Backend.supabase.auth }

    static func signIn(email: String, password: String) async throws {
        try await auth.signIn(email: email.trimmingCharacters(in: .whitespaces), password: password)
    }

    /// Returns true when Supabase wants the user to confirm their email first.
    static func signUp(email: String, password: String) async throws -> Bool {
        let res = try await auth.signUp(
            email: email.trimmingCharacters(in: .whitespaces), password: password,
            data: [
                "terms_accepted_version": .string(Config.termsVersion),
                "terms_accepted_at": .string(Dates.nowIso()),
                "age_confirmed": .bool(true),
            ],
            redirectTo: URL(string: Config.siteURL + "/welcome")
        )
        return res.session == nil
    }

    static func resetPassword(email: String) async throws {
        try await auth.resetPasswordForEmail(email.trimmingCharacters(in: .whitespaces), redirectTo: URL(string: Config.siteURL + "/update-password"))
    }

    /// Google through Supabase in a secure browser sheet; it returns to tttapp://login-callback.
    @MainActor
    static func signInWithGoogle() async throws {
        try await auth.signInWithOAuth(provider: .google, redirectTo: Config.authCallback)
    }

    // MARK: Sign in with Apple (required by App Store review because Google sign-in is offered)

    /// Random nonce: Apple gets its SHA-256, Supabase checks the raw value against the ID token.
    static func makeNonce() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return bytes.map { String(format: "%02x", $0) }.joined()
    }

    static func sha256(_ s: String) -> String {
        SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    static func signInWithApple(_ credential: ASAuthorizationAppleIDCredential, rawNonce: String) async throws {
        guard let tokenData = credential.identityToken, let idToken = String(data: tokenData, encoding: .utf8) else {
            throw NSError(domain: "TTT", code: 1, userInfo: [NSLocalizedDescriptionKey: "Apple didn't return a sign-in token."])
        }
        try await auth.signInWithIdToken(credentials: OpenIDConnectCredentials(provider: .apple, idToken: idToken, nonce: rawNonce))
        // Apple shares the name only on the first sign-in; keep it like Google's full_name.
        let name = [credential.fullName?.givenName, credential.fullName?.familyName].compactMap { $0 }.joined(separator: " ")
        if !name.isEmpty, (auth.currentUser?.userMetadata["full_name"]?.stringValue ?? "").isEmpty {
            _ = try? await auth.update(user: UserAttributes(data: ["full_name": .string(name)]))
        }
    }

    static func signOut() async {
        await Push.removeToken()
        try? await auth.signOut()
    }

    /// Turns Supabase errors into the same plain messages as the web and Android.
    static func message(_ error: Error) -> String {
        let text = (error as? AuthError)?.message ?? error.localizedDescription
        let lower = text.lowercased()
        if lower.contains("invalid login") || lower.contains("invalid credentials") { return "Wrong email or password." }
        if lower.contains("already registered") { return "That email already has an account. Sign in instead." }
        if lower.contains("email not confirmed") { return "Confirm your email first: check your inbox for our link." }
        if lower.contains("password") && lower.contains("6") { return "Use at least 6 characters for your password." }
        if (error as? ASWebAuthenticationSessionError)?.code == .canceledLogin { return "" }
        if (error as NSError).domain == NSURLErrorDomain { return "No connection. Check your internet and try again." }
        return text
    }
}
