import KinovnaKit
import SwiftUI

/// Parental lock: a lock over the image of a locked title and unlocking with the account PIN (as on the web).

/// Unlocking a locked title with the account PIN (before playing). After a correct PIN `onUnlocked`,
/// cancellation `onCancel` (on Apple TV also with the Menu button).
struct PinUnlockView: View {
    @Environment(Session.self) private var session
    let itemId: String
    let onUnlocked: () -> Void
    let onCancel: () -> Void

    @State private var pin = ""
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        VStack(spacing: 22) {
            Image(systemName: "lock.fill")
                .font(.system(size: 40))
                .foregroundStyle(.yellow)
            Text("Unlock title")
                .font(.title2.bold())
            Text("This title is locked by the parental lock. Enter the account PIN to play it.")
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
            PinPad(
                // typing clears the old error
                value: Binding(get: { pin }, set: { pin = $0; error = nil }),
                error: error,
                disabled: busy
            )
            HStack(spacing: 16) {
                Button("Cancel", action: onCancel)
                    .secondaryButtonStyle()
                Button(action: submit) {
                    if busy { ProgressView() } else { Text("Unlock") }
                }
                .primaryButtonStyle()
                .disabled(busy || !ParentalPin.isValid(pin))
            }
        }
        .padding(Metrics.padding / 2 + 16)
        .frame(maxWidth: 620)
        .background(.black.opacity(0.85), in: RoundedRectangle(cornerRadius: 24))
        #if os(tvOS)
        .onExitCommand(perform: onCancel)
        #endif
    }

    private func submit() {
        guard !busy, ParentalPin.isValid(pin) else { return }
        busy = true
        error = nil
        Task {
            defer { busy = false }
            do {
                let result = try await session.unlock(itemId: itemId, pin: pin)
                if result == .unlocked {
                    onUnlocked()
                } else {
                    pin = ""
                    error = Self.message(result)
                }
            } catch {
                pin = ""
                self.error = errorMessage(error)
            }
        }
    }

    /// Unlock error text.
    static func message(_ result: UnlockResult) -> String? {
        switch result {
        case .unlocked: return nil
        case .wrongPin: return String(localized: "Wrong PIN.")
        case .noPin: return String(localized: "The account has no PIN set. Ask the account owner to set one.")
        case .tooManyAttempts: return String(localized: "Too many wrong attempts. Try again later.")
        }
    }
}

/// PIN entry: dots for typed digits (at least 4) and a numeric keypad with delete.
/// On Apple TV the keys switch by focus. Submitted by the parent (Unlock button).
struct PinPad: View {
    @Binding var value: String
    var length = ParentalPin.maxLength
    var error: String?
    var disabled = false

    private static let rows = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"]]

    #if os(tvOS)
    private static let keyWidth: CGFloat = 120
    private static let keyHeight: CGFloat = 80
    private static let dotSize: CGFloat = 22
    #else
    private static let keyWidth: CGFloat = 76
    private static let keyHeight: CGFloat = 52
    private static let dotSize: CGFloat = 16
    #endif

    var body: some View {
        VStack(spacing: 18) {
            dots
            ErrorText(error: error)
            Grid(horizontalSpacing: 14, verticalSpacing: 14) {
                ForEach(Self.rows, id: \.self) { row in
                    GridRow {
                        ForEach(row, id: \.self) { digit in key(digit) }
                    }
                }
                GridRow {
                    Color.clear.frame(width: Self.keyWidth, height: Self.keyHeight)
                    key("0")
                    Button(action: erase) {
                        Image(systemName: "delete.left")
                            .font(.title2)
                            .frame(width: Self.keyWidth, height: Self.keyHeight)
                    }
                    .buttonStyle(.borderless)
                    .disabled(disabled || value.isEmpty)
                    .accessibilityLabel(Text("Delete digit"))
                }
            }
        }
    }

    private var dots: some View {
        HStack(spacing: 12) {
            ForEach(0..<max(ParentalPin.minLength, value.count), id: \.self) { index in
                Circle()
                    .fill(index < value.count ? Color.yellow : Color.clear)
                    .overlay(Circle().strokeBorder(error != nil ? Color.red : index < value.count ? Color.yellow : Color.secondary, lineWidth: 2))
                    .frame(width: Self.dotSize, height: Self.dotSize)
            }
        }
        .frame(height: Self.dotSize + 4)
        .animation(.easeOut(duration: 0.1), value: value.count)
        .accessibilityElement()
        .accessibilityLabel(Text(verbatim: "PIN"))
        .accessibilityValue(Text(verbatim: "\(value.count)"))
    }

    private func key(_ digit: String) -> some View {
        Button { press(digit) } label: {
            Text(verbatim: digit)
                .font(.title2.weight(.semibold))
                .frame(width: Self.keyWidth, height: Self.keyHeight)
        }
        .secondaryButtonStyle()
        .disabled(disabled)
    }

    private func press(_ digit: String) {
        guard !disabled, value.count < length else { return }
        value += digit
    }

    private func erase() {
        guard !disabled, !value.isEmpty else { return }
        value.removeLast()
    }
}

/// Lock over the image of a title locked by the profile's parental lock: blur and a lock.
private struct LockedOverlay: ViewModifier {
    let locked: Bool

    func body(content: Content) -> some View {
        content
            .blur(radius: locked ? 16 : 0, opaque: locked)
            .overlay {
                if locked {
                    ZStack {
                        Color.black.opacity(0.45)
                        VStack(spacing: 6) {
                            Image(systemName: "lock.fill")
                                .font(.title3)
                                .padding(10)
                                .background(.black.opacity(0.6), in: Circle())
                            Text("Locked")
                                .font(.caption2.weight(.semibold))
                                .textCase(.uppercase)
                        }
                        .foregroundStyle(.white)
                    }
                    .accessibilityElement(children: .combine)
                }
            }
    }
}

extension View {
    /// Image of a locked title (cards, episodes): blurred with a lock.
    func lockedOverlay(_ locked: Bool) -> some View {
        modifier(LockedOverlay(locked: locked))
    }
}
