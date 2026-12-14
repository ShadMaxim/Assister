import AppKit
import Speech

let args = CommandLine.arguments
let directory = URL(fileURLWithPath: args[1])
let output = URL(fileURLWithPath: args[2])
let locale = Locale(identifier: args[3])
let names = ["Android", "Room", "SQLDelight", "KSP", "Metro", "Compose", "CI", "Backend"]

@MainActor
final class Delegate: NSObject, NSApplicationDelegate {
    var report: [String: Any] = [
        "os": ProcessInfo.processInfo.operatingSystemVersionString,
        "locale": locale.identifier, "networkLabel": args[4], "localOnly": true,
        "date": ISO8601DateFormatter().string(from: Date())
    ]
    var rows = [[String: Any]]()
    var recognition: SFSpeechRecognitionTask?
    var requestID = UUID()
    var pending: CheckedContinuation<String, Error>?
    var timeout: Task<Void, Never>?

    func save() {
        report["rows"] = rows
        do {
            try JSONSerialization.data(withJSONObject: report, options: [.prettyPrinted, .sortedKeys])
                .write(to: output, options: .atomic)
        } catch { NSLog("T12: %@", error.localizedDescription); exit(1) }
    }

    func finish(_ result: Result<String, Error>) {
        guard let continuation = pending else { return }
        pending = nil
        timeout?.cancel()
        recognition = nil
        continuation.resume(with: result)
    }

    func recognize(_ recognizer: SFSpeechRecognizer, request: SFSpeechRecognitionRequest,
                   hints: [String]) async throws -> String {
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = false
        request.contextualStrings = hints
        return try await withCheckedThrowingContinuation { continuation in
            pending = continuation
            let id = UUID()
            requestID = id
            recognition = recognizer.recognitionTask(with: request) { [weak self] result, error in
                DispatchQueue.main.async {
                    guard let self, self.requestID == id else { return }
                    if let result, result.isFinal {
                        self.finish(.success(result.bestTranscription.formattedString))
                    } else if let error { self.finish(.failure(error)) }
                }
            }
            timeout = Task {
                do { try await Task.sleep(for: .seconds(45)) } catch { return }
                recognition?.cancel()
                finish(.failure(URLError(.timedOut)))
            }
        }
    }

    func applicationDidFinishLaunching(_ notification: Notification) {
        Task {
            await run()
            report["completed"] = true
            save()
            NSApp.terminate(nil)
        }
    }

    func run() async {
        var analyzer = "requiresMacOS26"
        if #available(macOS 26, *) {
            do { analyzer = try await Analyzer.prepare(locale, install: args.contains("--install")) }
            catch { analyzer = "error: \(error)" }
        }
        report["analyzer"] = analyzer
        let sf = SFSpeechRecognizer(locale: locale)
        report["sfResolved"] = sf?.locale.identifier ?? "none"
        let listed = SFSpeechRecognizer.supportedLocales().contains(locale)
        report["sfListed"] = listed
        report["sfAvailable"] = sf?.isAvailable ?? false
        report["sfLocal"] = sf?.supportsOnDeviceRecognition ?? false
        save()
        var engines = analyzer == "installed" ? ["SpeechAnalyzer"] : []
        if listed, let sf, sf.locale == locale, sf.isAvailable, sf.supportsOnDeviceRecognition {
            let status = await withCheckedContinuation { continuation in
                SFSpeechRecognizer.requestAuthorization { continuation.resume(returning: $0) }
            }
            report["authorization"] = status.rawValue
            if status == .authorized { engines.append("SFSpeechRecognizer") }
        }
        report["selected"] = engines.first ?? "text"
        save()
        if args.contains("--live") {
            guard engines.contains("SFSpeechRecognizer"), let sf else {
                report["live"] = "sfUnavailable"
                return
            }
            report["liveEngine"] = "SFSpeechRecognizer"
            do { try await measureLive(sf) }
            catch { report["live"] = String(describing: error) }
            return
        }
        for engine in engines {
            for context in [false, true] {
                let hints = context ? names : []
                for id in args.dropFirst(5) where !id.hasPrefix("--") {
                    let file = directory.appendingPathComponent(id + ".wav")
                    var row: [String: Any] = ["id": id, "engine": engine, "context": context]
                    let start = ProcessInfo.processInfo.systemUptime
                    do {
                        if engine == "SpeechAnalyzer", #available(macOS 26, *) {
                            row["text"] = try await Analyzer.transcribe(file, locale: locale, hints: hints)
                        } else if let sf {
                            row["text"] = try await recognize(sf, request: SFSpeechURLRecognitionRequest(url: file), hints: hints)
                        }
                    } catch { row["error"] = String(describing: error) }
                    row["elapsedSeconds"] = ProcessInfo.processInfo.systemUptime - start
                    rows.append(row)
                    save()
                }
            }
        }
    }
}

@main
struct Probe {
    @MainActor static func main() {
        guard args.count >= 6 else { exit(2) }
        let app = NSApplication.shared
        let delegate = Delegate()
        app.delegate = delegate
        app.setActivationPolicy(.accessory)
        withExtendedLifetime(delegate) { app.run() }
    }
}
