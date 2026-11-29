import AppKit
import AVFoundation
import Speech

final class AppDelegate: NSObject, NSApplicationDelegate {
    private var window: NSWindow!
    private let status = NSTextField(labelWithString: "Нажмите кнопку для проверки разрешения.")

    func applicationDidFinishLaunching(_ notification: Notification) {
        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 520, height: 220), styleMask: [.titled, .closable], backing: .buffered, defer: false)
        window.title = "Assister — проверка разрешений"
        window.center()
        let stack = NSStackView()
        stack.orientation = .vertical
        stack.spacing = 16
        stack.translatesAutoresizingMaskIntoConstraints = false
        let microphone = NSButton(title: "Проверить микрофон", target: self, action: #selector(requestMicrophone))
        let speech = NSButton(title: "Проверить распознавание", target: self, action: #selector(requestSpeech))
        status.alignment = .center
        stack.addArrangedSubview(status)
        stack.addArrangedSubview(microphone)
        stack.addArrangedSubview(speech)
        window.contentView!.addSubview(stack)
        NSLayoutConstraint.activate([stack.centerXAnchor.constraint(equalTo: window.contentView!.centerXAnchor), stack.centerYAnchor.constraint(equalTo: window.contentView!.centerYAnchor)])
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)
    }

    @objc private func requestMicrophone() {
        AVCaptureDevice.requestAccess(for: .audio) { granted in
            DispatchQueue.main.async { self.status.stringValue = granted ? "Микрофон: разрешён" : "Микрофон: отказано" }
        }
    }

    @objc private func requestSpeech() {
        SFSpeechRecognizer.requestAuthorization { result in
            let text: String
            switch result {
            case .authorized: text = "Распознавание: разрешено"
            case .denied: text = "Распознавание: отказано"
            case .restricted: text = "Распознавание: ограничено системой"
            case .notDetermined: text = "Распознавание: разрешение не определено"
            @unknown default: text = "Распознавание: неизвестный статус"
            }
            DispatchQueue.main.async { self.status.stringValue = text }
        }
    }

    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()
