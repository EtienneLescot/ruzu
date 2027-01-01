import AVFoundation
import SwiftUI
import UIKit

struct QrScannerSheet: View {
    let onCodeScanned: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var cameraError: String?
    @State private var scannedFeedbackTrigger = 0
    @State private var reticlePulse = false

    var body: some View {
        NavigationStack {
            ZStack {
                RuzuTheme.shell.ignoresSafeArea()

                if let cameraError {
                    VStack(spacing: 14) {
                        Image(systemName: "qrcode.viewfinder")
                            .font(.system(size: 44))
                            .foregroundStyle(RuzuTheme.jade)
                        Text(cameraError)
                            .font(.subheadline)
                            .foregroundStyle(RuzuTheme.textMuted)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 28)

                        if AVCaptureDevice.authorizationStatus(for: .video) == .denied {
                            Button {
                                if let settingsUrl = URL(string: UIApplication.openSettingsURLString) {
                                    UIApplication.shared.open(settingsUrl, options: [:], completionHandler: nil)
                                }
                            } label: {
                                Label(tr("Ouvrir les réglages iOS", "Open iOS Settings"), systemImage: "gearshape.fill")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(RuzuTheme.onInk)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(RuzuTheme.jade)
                            .padding(.top, 4)
                        }
                    }
                } else {
                    QrCameraRepresentable(
                        onCodeScanned: { code in
                            scannedFeedbackTrigger += 1
                            dismiss()
                            onCodeScanned(code)
                        },
                        onError: { err in
                            cameraError = err
                        }
                    )
                    .ignoresSafeArea()

                    VStack {
                        Spacer()
                        RoundedRectangle(cornerRadius: 24, style: .continuous)
                            .stroke(RuzuTheme.jade, lineWidth: 2.5)
                            .frame(width: 240, height: 240)
                            .scaleEffect(reticlePulse && !reduceMotion ? 1.02 : 1.0)
                            .shadow(color: RuzuTheme.celadon.opacity(reticlePulse ? 0.55 : 0.30), radius: 16)
                        Spacer()
                        HStack(spacing: 8) {
                            Image(systemName: "qrcode.viewfinder")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(RuzuTheme.mascotPaper)
                                .ruzuBreatheOrPulse(isActive: true)
                            Text(tr("Vise le QR code affiché par ton serveur privé Ruzu", "Point at the QR code shown by your private Ruzu server"))
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(RuzuTheme.mascotPaper)
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(Color.black.opacity(0.48), in: Capsule())
                        .background(.ultraThinMaterial, in: Capsule())
                        .overlay(Capsule().strokeBorder(Color.white.opacity(0.22), lineWidth: 0.8))
                        .padding(.bottom, 32)
                    }
                    .task(id: reduceMotion) {
                        var resetTx = Transaction()
                        resetTx.disablesAnimations = true
                        withTransaction(resetTx) {
                            reticlePulse = false
                        }
                        guard !reduceMotion else { return }
                        try? await Task.sleep(for: .milliseconds(16))
                        guard !Task.isCancelled else { return }
                        withAnimation(.easeInOut(duration: 1.8).repeatForever(autoreverses: true)) {
                            reticlePulse = true
                        }
                    }
                }
            }
            .navigationTitle(tr("Scanner le QR code", "Scan QR Code"))
            .navigationBarTitleDisplayMode(.inline)
            .sensoryFeedback(.success, trigger: scannedFeedbackTrigger)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
        }
        .ruzuGlassSheet()
    }
}

private struct QrCameraRepresentable: UIViewControllerRepresentable {
    let onCodeScanned: (String) -> Void
    let onError: (String) -> Void

    func makeUIViewController(context: Context) -> QrScannerViewController {
        let vc = QrScannerViewController()
        vc.onCodeScanned = onCodeScanned
        vc.onError = onError
        return vc
    }

    func updateUIViewController(_ uiViewController: QrScannerViewController, context: Context) {}
}

private final class QrScannerViewController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onCodeScanned: ((String) -> Void)?
    var onError: ((String) -> Void)?

    private let captureSession = AVCaptureSession()
    private var previewLayer: AVCaptureVideoPreviewLayer?
    private var didEmit = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black

        guard let videoCaptureDevice = AVCaptureDevice.default(for: .video) else {
            onError?(tr(
                "Caméra indisponible sur cet appareil. Utilise « Entrer l'adresse de mon serveur ».",
                "Camera unavailable on this device. Use \"Enter my server URL\"."
            ))
            return
        }
        guard let videoInput = try? AVCaptureDeviceInput(device: videoCaptureDevice),
              captureSession.canAddInput(videoInput) else {
            onError?(tr(
                "Autorise l'accès à la caméra dans Réglages pour scanner le QR code.",
                "Allow camera access in Settings to scan the QR code."
            ))
            return
        }
        captureSession.addInput(videoInput)

        let metadataOutput = AVCaptureMetadataOutput()
        guard captureSession.canAddOutput(metadataOutput) else {
            onError?(tr("Scanner QR indisponible.", "QR scanner unavailable."))
            return
        }
        captureSession.addOutput(metadataOutput)
        metadataOutput.setMetadataObjectsDelegate(self, queue: DispatchQueue.main)
        metadataOutput.metadataObjectTypes = [.qr]

        let preview = AVCaptureVideoPreviewLayer(session: captureSession)
        preview.frame = view.layer.bounds
        preview.videoGravity = .resizeAspectFill
        view.layer.addSublayer(preview)
        previewLayer = preview

        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            self?.captureSession.startRunning()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        previewLayer?.frame = view.layer.bounds
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        if captureSession.isRunning {
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                self?.captureSession.stopRunning()
            }
        }
    }

    func metadataOutput(
        _ output: AVCaptureMetadataOutput,
        didOutput metadataObjects: [AVMetadataObject],
        from connection: AVCaptureConnection
    ) {
        guard !didEmit,
              let obj = metadataObjects.first as? AVMetadataMachineReadableCodeObject,
              let raw = obj.stringValue?.trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else {
            return
        }
        didEmit = true
        captureSession.stopRunning()
        onCodeScanned?(raw)
    }
}
