import Foundation
import Speech
import AppKit

final class Delegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        SFSpeechRecognizer.requestAuthorization { status in
            guard status == .authorized, let recognizer = SFSpeechRecognizer(locale: Locale(identifier: "ru-RU")), recognizer.supportsOnDeviceRecognition else {
                try? "Распознавание или локальный режим недоступны".write(toFile: "/private/tmp/assister-t12/error.txt", atomically: true, encoding: .utf8)
                DispatchQueue.main.async { NSApp.terminate(nil) }
                return
            }
            DispatchQueue.global(qos: .userInitiated).async {
                let directory = ProcessInfo.processInfo.environment["ASSISTER_VOICE_CORPUS_DIR"] ?? FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("StudioProjects/Assister/docs/voice-corpus/local-audio/live").path
                let names = ["quiet-01", "quiet-02", "household-01", "household-02", "pause-01", "pause-02", "correction-01", "correction-02"]
                var rows = [[String: Any]]()
                for contextEnabled in [false, true] {
                    for name in names {
                        let request = SFSpeechURLRecognitionRequest(url: URL(fileURLWithPath: "\(directory)/\(name).wav"))
                        request.requiresOnDeviceRecognition = true
                        request.shouldReportPartialResults = false
                        if contextEnabled { request.contextualStrings = ["Android", "Room", "SQLDelight", "KSP", "Metro", "Compose", "CI", "Backend"] }
                        let done = DispatchSemaphore(value: 0)
                        let start = Date()
                        let lock = NSLock()
                        var finished = false
                        var text = ""
                        var failure = ""
                        let task = recognizer.recognitionTask(with: request) { result, error in
                            lock.lock()
                            defer { lock.unlock() }
                            guard !finished else { return }
                            if let result = result, result.isFinal { text = result.bestTranscription.formattedString; finished = true; done.signal() }
                            else if let error = error { failure = error.localizedDescription; finished = true; done.signal() }
                        }
                        if done.wait(timeout: .now() + 45) == .timedOut { task.cancel(); lock.lock(); finished = true; failure = "timeout"; lock.unlock() }
                        lock.lock()
                        rows.append(["id": name, "context": contextEnabled, "text": text, "error": failure, "elapsedSeconds": Date().timeIntervalSince(start)])
                        lock.unlock()
                    }
                }
                let data = try! JSONSerialization.data(withJSONObject: rows, options: [.prettyPrinted, .sortedKeys])
                try! data.write(to: URL(fileURLWithPath: "/private/tmp/assister-t12/results.json"))
                DispatchQueue.main.async { NSApp.terminate(nil) }
            }
        }
    }
}
let app = NSApplication.shared
let delegate = Delegate()
app.delegate = delegate
app.setActivationPolicy(.accessory)
app.run()
