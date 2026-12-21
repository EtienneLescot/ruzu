import Foundation
import UIKit
import UniformTypeIdentifiers

private enum ExtractedSharePayload: Sendable {
    case url(String)
    case text(String)
    case filename(String)
}

final class ShareViewController: UIViewController {
    private let statusLabel = UILabel()
    private let activityIndicator = UIActivityIndicatorView(style: .medium)
    private var hasStartedExtraction = false

    override func viewDidLoad() {
        super.viewDidLoad()
        setupMatsuUi()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        guard !hasStartedExtraction else { return }
        hasStartedExtraction = true
        Task { @MainActor in
            await processSharedItems()
        }
    }

    private func setupMatsuUi() {
        view.backgroundColor = UIColor(red: 0.063, green: 0.102, blue: 0.071, alpha: 0.96)

        let card = UIView()
        card.backgroundColor = UIColor(red: 0.094, green: 0.141, blue: 0.106, alpha: 1.0)
        card.layer.cornerRadius = 18
        card.layer.borderWidth = 1
        card.layer.borderColor = UIColor(red: 0.925, green: 0.941, blue: 0.894, alpha: 0.16).cgColor
        card.translatesAutoresizingMaskIntoConstraints = false

        activityIndicator.color = UIColor(red: 0.659, green: 0.776, blue: 0.612, alpha: 1.0)
        activityIndicator.startAnimating()
        activityIndicator.translatesAutoresizingMaskIntoConstraints = false

        statusLabel.text = tr("Envoi vers Ruzu…", "Sending to Ruzu…")
        statusLabel.font = .preferredFont(forTextStyle: .subheadline)
        statusLabel.textColor = UIColor(red: 0.961, green: 0.949, blue: 0.914, alpha: 1.0)
        statusLabel.textAlignment = .center
        statusLabel.numberOfLines = 2
        statusLabel.translatesAutoresizingMaskIntoConstraints = false

        let stack = UIStackView(arrangedSubviews: [activityIndicator, statusLabel])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false

        card.addSubview(stack)
        view.addSubview(card)

        NSLayoutConstraint.activate([
            card.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            card.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            card.widthAnchor.constraint(lessThanOrEqualToConstant: 280),
            card.widthAnchor.constraint(greaterThanOrEqualToConstant: 200),
            stack.topAnchor.constraint(equalTo: card.topAnchor, constant: 24),
            stack.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -24),
            stack.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 20),
            stack.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -20)
        ])
    }

    private func processSharedItems() async {
        guard let inputItems = extensionContext?.inputItems as? [NSExtensionItem], !inputItems.isEmpty else {
            finishExtension()
            return
        }

        var texts: [String] = []
        var firstUrl: String?
        var filenames: [String] = []

        for item in inputItems {
            if let content = item.attributedContentText?.string.trimmingCharacters(in: .whitespacesAndNewlines),
               !content.isEmpty {
                texts.append(content)
            }
            let attachments = item.attachments ?? []
            for provider in attachments {
                if let extracted = await extractAttachment(from: provider) {
                    switch extracted {
                    case let .url(urlString):
                        if firstUrl == nil {
                            firstUrl = urlString
                        } else if !texts.contains(urlString) {
                            texts.append(urlString)
                        }
                    case let .text(text):
                        if !texts.contains(text) {
                            texts.append(text)
                        }
                    case let .filename(name):
                        if !filenames.contains(name) {
                            filenames.append(name)
                        }
                    }
                }
            }
        }

        let joinedText = texts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
        let inboxItem = SharedInboxItem(
            text: joinedText,
            url: firstUrl,
            attachmentNames: filenames
        )

        if !inboxItem.composedPrompt.isEmpty {
            SharedInboxStore.shared.enqueueInboxItem(inboxItem)
            statusLabel.text = tr("Transmis à Ruzu", "Sent to Ruzu")
            if let shareUrl = URL(string: "ruzu://share") {
                extensionContext?.open(shareUrl) { [weak self] _ in
                    Task { @MainActor [weak self] in
                        self?.finishExtension()
                    }
                }
                return
            }
        }

        finishExtension()
    }

    private func extractAttachment(from provider: NSItemProvider) async -> ExtractedSharePayload? {
        if provider.hasItemConformingToTypeIdentifier(UTType.url.identifier) {
            return await loadItemValue(from: provider, typeIdentifier: UTType.url.identifier)
        }
        if provider.hasItemConformingToTypeIdentifier(UTType.plainText.identifier) {
            return await loadItemValue(from: provider, typeIdentifier: UTType.plainText.identifier)
        }
        if provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
            let suggested = provider.suggestedName?.trimmingCharacters(in: .whitespacesAndNewlines)
            return .filename((suggested?.isEmpty == false) ? suggested! : tr("image-partagee.jpg", "shared-image.jpg"))
        }
        if provider.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) {
            return await loadItemValue(from: provider, typeIdentifier: UTType.fileURL.identifier)
        }
        if provider.hasItemConformingToTypeIdentifier(UTType.data.identifier) {
            let suggested = provider.suggestedName?.trimmingCharacters(in: .whitespacesAndNewlines)
            return .filename((suggested?.isEmpty == false) ? suggested! : tr("fichier-partage", "shared-file"))
        }
        return nil
    }

    private func loadItemValue(
        from provider: NSItemProvider,
        typeIdentifier: String
    ) async -> ExtractedSharePayload? {
        let fallbackName = provider.suggestedName?.trimmingCharacters(in: .whitespacesAndNewlines)
        return await withCheckedContinuation { continuation in
            provider.loadItem(forTypeIdentifier: typeIdentifier, options: nil) { item, _ in
                if let url = item as? URL {
                    if url.isFileURL {
                        let name = url.lastPathComponent.isEmpty ? (fallbackName ?? tr("fichier", "file")) : url.lastPathComponent
                        continuation.resume(returning: .filename(name))
                    } else {
                        continuation.resume(returning: .url(url.absoluteString))
                    }
                } else if let str = item as? String {
                    let clean = str.trimmingCharacters(in: .whitespacesAndNewlines)
                    continuation.resume(returning: clean.isEmpty ? nil : .text(clean))
                } else if let data = item as? Data,
                          let str = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines),
                          !str.isEmpty {
                    continuation.resume(returning: .text(str))
                } else if let fallbackName, !fallbackName.isEmpty {
                    continuation.resume(returning: .filename(fallbackName))
                } else {
                    continuation.resume(returning: nil)
                }
            }
        }
    }

    private func finishExtension() {
        activityIndicator.stopAnimating()
        extensionContext?.completeRequest(returningItems: [], completionHandler: nil)
    }
}
