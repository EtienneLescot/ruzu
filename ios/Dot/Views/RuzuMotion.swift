import SwiftUI

/// Centralized motion tokens, tactile button styles, and iOS 17/18-safe symbol effect helpers.
/// Every animation helper respects `@Environment(\.accessibilityReduceMotion)`.
enum RuzuMotion {
    // MARK: - Spatial Springs (movement, scale, shape, layout)
    static let spatialFast = Animation.spring(response: 0.28, dampingFraction: 0.72)
    static let spatialDefault = Animation.spring(response: 0.42, dampingFraction: 0.80)
    static let spatialSlow = Animation.spring(response: 0.56, dampingFraction: 0.84)
    static let playfulBounce = Animation.spring(response: 0.40, dampingFraction: 0.56)

    // MARK: - Effects Curves (opacity, tint, subtle crossfade — no overshoot)
    static let effectsFast = Animation.easeOut(duration: 0.16)
    static let effectsDefault = Animation.easeInOut(duration: 0.24)
    static let effectsSlow = Animation.easeInOut(duration: 0.36)

    /// Resolves a spatial or playful animation into a calm opacity-friendly curve under Reduce Motion.
    static func resolve(_ animation: Animation, reduceMotion: Bool) -> Animation {
        reduceMotion ? .easeInOut(duration: 0.16) : animation
    }

    /// Standard card / message insertion transition that degrades to pure opacity under Reduce Motion.
    static func insertionTransition(reduceMotion: Bool) -> AnyTransition {
        if reduceMotion {
            return .opacity
        }
        return .asymmetric(
            insertion: .opacity
                .combined(with: .scale(scale: 0.96, anchor: .bottom))
                .combined(with: .offset(y: 8)),
            removal: .opacity
        )
    }
}

/// Tactile spring press button style matching iOS HIG micro-interactions.
struct RuzuSpringButtonStyle: ButtonStyle {
    var pressedScale: CGFloat = 0.965
    var pressedOpacity: Double = 0.92

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? pressedScale : 1.0)
            .opacity(configuration.isPressed ? pressedOpacity : 1.0)
            .animation(
                RuzuMotion.resolve(RuzuMotion.spatialFast, reduceMotion: reduceMotion),
                value: configuration.isPressed
            )
    }
}

// MARK: - iOS 17 / iOS 18 Guarded SF Symbol Effects (Reduce Motion Aware)

private struct RuzuBreatheOrPulseModifier: ViewModifier {
    let isActive: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        let active = isActive && !reduceMotion
        if #available(iOS 18.0, *) {
            content.symbolEffect(.breathe.pulse, isActive: active)
        } else {
            content.symbolEffect(.pulse, isActive: active)
        }
    }
}

private struct RuzuWiggleOrBounceModifier<Value: Equatable>: ViewModifier {
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if reduceMotion {
            content
        } else if #available(iOS 18.0, *) {
            content.symbolEffect(.wiggle, value: value)
        } else {
            content.symbolEffect(.bounce, value: value)
        }
    }
}

private struct RuzuRotateOrBounceModifier<Value: Equatable>: ViewModifier {
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if reduceMotion {
            content
        } else if #available(iOS 18.0, *) {
            content.symbolEffect(.rotate, value: value)
        } else {
            content.symbolEffect(.bounce, value: value)
        }
    }
}

private struct RuzuVariableColorModifier: ViewModifier {
    let isActive: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.symbolEffect(.variableColor.iterative, isActive: isActive && !reduceMotion)
    }
}

private struct RuzuBounceModifier<Value: Equatable>: ViewModifier {
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if reduceMotion {
            content
        } else {
            content.symbolEffect(.bounce, value: value)
        }
    }
}

private struct RuzuBounceUpModifier<Value: Equatable>: ViewModifier {
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        if reduceMotion {
            content
        } else {
            content.symbolEffect(.bounce.up, value: value)
        }
    }
}

extension View {
    func ruzuBreatheOrPulse(isActive: Bool) -> some View {
        modifier(RuzuBreatheOrPulseModifier(isActive: isActive))
    }

    func ruzuWiggleOrBounce<Value: Equatable>(value: Value) -> some View {
        modifier(RuzuWiggleOrBounceModifier(value: value))
    }

    func ruzuRotateOrBounce<Value: Equatable>(value: Value) -> some View {
        modifier(RuzuRotateOrBounceModifier(value: value))
    }

    func ruzuVariableColor(isActive: Bool) -> some View {
        modifier(RuzuVariableColorModifier(isActive: isActive))
    }

    func ruzuBounce<Value: Equatable>(value: Value) -> some View {
        modifier(RuzuBounceModifier(value: value))
    }

    func ruzuBounceUp<Value: Equatable>(value: Value) -> some View {
        modifier(RuzuBounceUpModifier(value: value))
    }
}
