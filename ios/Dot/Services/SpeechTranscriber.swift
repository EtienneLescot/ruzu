import AVFoundation
import Foundation
import Observation
import Speech

@MainActor
@Observable
public final class SpeechTranscriber {
    public var isRecording = false
    public var errorMessage: String?

    private let recognizer = SFSpeechRecognizer(locale: Locale(identifier: L10n.isFr ? "fr-FR" : "en-US")) ?? SFSpeechRecognizer()
    private let audioEngine = AVAudioEngine()
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?

    public init() {}

    public func toggleRecording(onTranscript: @escaping (String) -> Void) {
        if isRecording {
            stop()
            return
        }
        Task {
            await start(onTranscript: onTranscript)
        }
    }

    public func stop() {
        audioEngine.stop()
        audioEngine.inputNode.removeTap(onBus: 0)
        recognitionRequest?.endAudio()
        recognitionTask?.cancel()
        recognitionRequest = nil
        recognitionTask = nil
        isRecording = false
    }

    private func start(onTranscript: @escaping (String) -> Void) async {
        let speechAllowed = await withCheckedContinuation { cont in
            SFSpeechRecognizer.requestAuthorization { status in
                cont.resume(returning: status == .authorized)
            }
        }
        guard speechAllowed else {
            errorMessage = tr("Autorisation de reconnaissance vocale refusée.", "Speech recognition permission denied.")
            return
        }

        let micAllowed = await AVAudioApplication.requestRecordPermission()
        guard micAllowed else {
            errorMessage = tr("Autorisation microphone refusée.", "Microphone permission denied.")
            return
        }

        guard let recognizer, recognizer.isAvailable else {
            errorMessage = tr("Reconnaissance vocale indisponible.", "Speech recognition unavailable.")
            return
        }

        do {
            let audioSession = AVAudioSession.sharedInstance()
            try audioSession.setCategory(.record, mode: .measurement, options: .duckOthers)
            try audioSession.setActive(true, options: .notifyOthersOnDeactivation)

            let request = SFSpeechAudioBufferRecognitionRequest()
            request.shouldReportPartialResults = true
            self.recognitionRequest = request

            let inputNode = audioEngine.inputNode
            let format = inputNode.outputFormat(forBus: 0)
            inputNode.removeTap(onBus: 0)
            inputNode.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in
                request.append(buffer)
            }

            audioEngine.prepare()
            try audioEngine.start()
            isRecording = true

            recognitionTask = recognizer.recognitionTask(with: request) { [weak self] result, error in
                Task { @MainActor [weak self] in
                    guard let self else { return }
                    if let result {
                        onTranscript(result.bestTranscription.formattedString)
                        if result.isFinal {
                            self.stop()
                        }
                    } else if error != nil {
                        self.stop()
                    }
                }
            }
        } catch {
            errorMessage = tr("Erreur micro : \(error.localizedDescription)", "Microphone error: \(error.localizedDescription)")
            stop()
        }
    }
}
