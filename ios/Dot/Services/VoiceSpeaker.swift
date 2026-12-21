import AVFoundation
import Foundation
import Observation

@MainActor
@Observable
public final class VoiceSpeaker {
    public var speakingMessageId: Int64?

    public var isSpeaking: Bool {
        speakingMessageId != nil
    }

    private let synthesizer = AVSpeechSynthesizer()
    private let delegateProxy: SynthDelegateProxy
    private var activeUtteranceId: ObjectIdentifier?

    public init() {
        let proxy = SynthDelegateProxy()
        self.delegateProxy = proxy
        self.synthesizer.delegate = proxy
        proxy.onUtteranceEnded = { [weak self] endedId in
            Task { @MainActor [weak self] in
                guard let self, self.activeUtteranceId == endedId else { return }
                self.activeUtteranceId = nil
                self.speakingMessageId = nil
            }
        }
    }

    public func toggleSpeak(text: String, messageId: Int64) {
        if speakingMessageId == messageId {
            stop()
        } else {
            speak(text: text, messageId: messageId)
        }
    }

    public func speak(text: String, messageId: Int64) {
        let cleaned = Self.cleanMarkdownForSpeech(text)
        guard !cleaned.isEmpty else { return }

        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
        }

        let audioSession = AVAudioSession.sharedInstance()
        try? audioSession.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
        try? audioSession.setActive(true, options: .notifyOthersOnDeactivation)

        let utterance = AVSpeechUtterance(string: cleaned)
        utterance.voice = AVSpeechSynthesisVoice(language: L10n.isFr ? "fr-FR" : "en-US")
        utterance.rate = AVSpeechUtteranceDefaultSpeechRate

        let uid = ObjectIdentifier(utterance)
        activeUtteranceId = uid
        speakingMessageId = messageId
        synthesizer.speak(utterance)
    }

    public func stop() {
        activeUtteranceId = nil
        speakingMessageId = nil
        if synthesizer.isSpeaking || synthesizer.isPaused {
            synthesizer.stopSpeaking(at: .immediate)
        }
    }

    nonisolated public static func cleanMarkdownForSpeech(_ raw: String) -> String {
        var text = raw
        // Replace fenced code blocks with a concise spoken cue
        text = text.replacingOccurrences(
            of: "```[\\s\\S]*?```",
            with: tr(" bloc de code ", " code block "),
            options: .regularExpression
        )
        // Replace markdown links [label](url) with just label
        text = text.replacingOccurrences(
            of: "\\[([^\\]]+)\\]\\([^\\)]+\\)",
            with: "$1",
            options: .regularExpression
        )
        // Strip markdown formatting symbols
        for token in ["**", "__", "`", "###", "##", "#", "~~"] {
            text = text.replacingOccurrences(of: token, with: "")
        }
        // Replace bullet list prefixes with natural pauses
        text = text.replacingOccurrences(
            of: "(?m)^\\s*[-*•]\\s+",
            with: "",
            options: .regularExpression
        )
        // Collapse extra whitespace
        text = text.replacingOccurrences(
            of: "\\s+",
            with: " ",
            options: .regularExpression
        )
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

private final class SynthDelegateProxy: NSObject, AVSpeechSynthesizerDelegate, @unchecked Sendable {
    var onUtteranceEnded: (@Sendable (ObjectIdentifier) -> Void)?

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        onUtteranceEnded?(ObjectIdentifier(utterance))
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        onUtteranceEnded?(ObjectIdentifier(utterance))
    }
}
