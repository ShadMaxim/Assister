import AppKit
import AVFoundation
import Speech

extension Delegate {
    func measureLive(_ recognizer: SFSpeechRecognizer) async throws {
        let prompt = NSAlert()
        prompt.messageText = "Замер T12 с микрофона"
        prompt.informativeText = "Произнесите команду и сразу нажмите «Стоп». Расшифровка останется в локальном JSON."
        prompt.addButton(withTitle: "Начать")
        prompt.addButton(withTitle: "Отмена")
        NSApp.activate(ignoringOtherApps: true)
        guard prompt.runModal() == .alertFirstButtonReturn else {
            report["live"] = "cancelled"
            return
        }
        guard await AVCaptureDevice.requestAccess(for: .audio) else {
            report["live"] = "microphoneDenied"
            return
        }
        let audio = AVAudioEngine()
        let input = audio.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0 else {
            report["live"] = "noInput"
            return
        }
        let request = SFSpeechAudioBufferRecognitionRequest()
        input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in request.append(buffer) }
        var stopped: TimeInterval?
        let alert = NSAlert()
        alert.messageText = "Говорите…"
        let button = alert.addButton(withTitle: "Стоп")
        let stop = StopAction {
            guard stopped == nil else { return }
            stopped = ProcessInfo.processInfo.systemUptime
            audio.stop()
            request.endAudio()
            button.isEnabled = false
            alert.messageText = "Ожидание результата…"
        }
        button.target = stop
        button.action = #selector(StopAction.invoke)
        defer {
            audio.stop()
            input.removeTap(onBus: 0)
            alert.window.orderOut(nil)
            button.target = nil
            withExtendedLifetime(stop) {}
        }
        try audio.start()
        alert.window.center()
        alert.window.makeKeyAndOrderFront(nil)
        let text = try await recognize(recognizer, request: request, hints: names)
        let end = ProcessInfo.processInfo.systemUptime
        report["liveText"] = text
        report["live"] = stopped == nil ? "finalBeforeStop" : "finished"
        if let stopped { report["stopToFinalSeconds"] = end - stopped }
    }
}

@MainActor
private final class StopAction: NSObject {
    let action: () -> Void
    init(_ action: @escaping () -> Void) { self.action = action }
    @objc func invoke() { action() }
}
