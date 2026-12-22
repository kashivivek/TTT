import AuthenticationServices
import SwiftUI

/// Sign in / sign up, same flow and wording as AuthScreen.kt and the website.
struct AuthView: View {
    @State private var signUp = false
    @State private var email = ""
    @State private var password = ""
    @State private var terms = false
    @State private var busy = false
    @State private var error: String?
    @State private var message: String?
    @State private var nonce = ""
    @Environment(\.openURL) private var openURL

    private var canSubmit: Bool { !busy && email.contains("@") && password.count >= 6 && (!signUp || terms) }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("TTT").font(.system(size: 40, weight: .black)).foregroundStyle(Theme.yellow)
                Text(signUp ? "Create your account" : "Welcome back").font(.title2.bold())
                Text("Track every show and movie, never miss an episode.").foregroundStyle(Theme.muted)

                SignInWithAppleButton(signUp ? .signUp : .signIn) { req in
                    nonce = AuthRepo.makeNonce()
                    req.requestedScopes = [.fullName, .email]
                    req.nonce = AuthRepo.sha256(nonce)
                } onCompletion: { result in
                    switch result {
                    case .success(let auth):
                        guard let cred = auth.credential as? ASAuthorizationAppleIDCredential else { return }
                        run { try await AuthRepo.signInWithApple(cred, rawNonce: nonce) }
                    case .failure(let e):
                        if (e as? ASAuthorizationError)?.code != .canceled { error = AuthRepo.message(e) }
                    }
                }
                .signInWithAppleButtonStyle(.white)
                .frame(height: 50)
                .disabled(busy || (signUp && !terms))
                .opacity(signUp && !terms ? 0.5 : 1)
                .padding(.top, 8)

                Button { run { try await AuthRepo.signInWithGoogle() } } label: {
                    Text("Continue with Google").frame(maxWidth: .infinity, minHeight: 28)
                }
                .buttonStyle(OutlineButton())
                .disabled(busy || (signUp && !terms))

                Text("or").foregroundStyle(Theme.muted).frame(maxWidth: .infinity)

                TTTField(placeholder: "Email", text: $email)
                    .textContentType(.emailAddress).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                TTTField(placeholder: "Password", text: $password, secure: true)
                    .textContentType(signUp ? .newPassword : .password)
                    .submitLabel(.go).onSubmit { if canSubmit { submit() } }

                if signUp {
                    Toggle(isOn: $terms) {
                        Text("I'm 13 or older and agree to the Terms and Privacy Policy").font(.footnote)
                    }.toggleStyle(CheckboxStyle())
                    HStack {
                        Button("Terms") { openURL(URL(string: Config.siteURL + "/terms")!) }
                        Button("Privacy") { openURL(URL(string: Config.siteURL + "/privacy")!) }
                    }.font(.footnote)
                }

                if let error { Text(error).foregroundStyle(Theme.error).font(.callout) }
                if let message { Text(message).foregroundStyle(Theme.yellow).font(.callout) }

                Button(action: submit) {
                    Group { if busy { ProgressView().tint(.black) } else { Text(signUp ? "Create account" : "Sign in") } }
                        .frame(maxWidth: .infinity, minHeight: 28)
                }
                .buttonStyle(YellowButton(enabled: canSubmit)).disabled(!canSubmit)

                if !signUp {
                    Button("Forgot password?") {
                        run {
                            try await AuthRepo.resetPassword(email: email)
                            message = "If that email has an account, a reset link is on its way."
                        }
                    }.disabled(busy || !email.contains("@"))
                }
                Button(signUp ? "Already have an account? Sign in" : "New to TTT? Create an account") {
                    signUp.toggle(); error = nil; message = nil
                }
            }
            .padding(24).frame(maxWidth: 440)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Theme.bg.ignoresSafeArea())
    }

    private func submit() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        run {
            if signUp {
                if try await AuthRepo.signUp(email: email, password: password) {
                    message = "Check your email to confirm your account, then sign in."
                }
            } else {
                try await AuthRepo.signIn(email: email, password: password)
            }
        }
    }

    private func run(_ block: @escaping () async throws -> Void) {
        busy = true; error = nil; message = nil
        Task {
            do { try await block() } catch {
                let m = AuthRepo.message(error)
                self.error = m.isEmpty ? nil : m
            }
            busy = false
        }
    }
}

struct CheckboxStyle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button { configuration.isOn.toggle() } label: {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: configuration.isOn ? "checkmark.square.fill" : "square")
                    .foregroundStyle(configuration.isOn ? Theme.yellow : Theme.muted).font(.title3)
                configuration.label.foregroundStyle(Theme.text).multilineTextAlignment(.leading)
            }
        }.buttonStyle(.plain)
    }
}
