import AVFoundation
import SwiftUI
import UIKit

struct QrScannerSheet: View {
    let onCodeScanned: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var cameraError: String?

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
                        RoundedRectangle(cornerRadius: 22)
                            .stroke(RuzuTheme.jade, lineWidth: 2.5)
                            .frame(width: 240, height: 240)
                            .shadow(color: RuzuTheme.celadon.opacity(0.45), radius: 14)
                        Spacer()
                        Text(tr("Vise le QR code affiché par ton serveur privé Ruzu", "Point at the QR code shown by your private Ruzu server"))
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 10)
                            .background(.black.opacity(0.65))
                            .clipShape(Capsule())
                            .padding(.bottom, 32)
                    }
                }
            }
            .navigationTitle(tr("Scanner le QR code", "Scan QR Code"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button(tr("Fermer", "Close")) { dismiss() }
                }
            }
        }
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
