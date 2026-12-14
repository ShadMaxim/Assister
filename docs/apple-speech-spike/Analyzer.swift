import AVFoundation
import Speech

@available(macOS 26, *)
enum Analyzer {
    static func prepare(_ locale: Locale, install: Bool) async throws -> String {
        guard SpeechTranscriber.isAvailable else { return "unavailable" }
        guard await SpeechTranscriber.supportedLocales.contains(locale) else { return "unsupportedLocale" }
        let modules = [SpeechTranscriber(locale: locale, preset: .transcription)]
        let status = await AssetInventory.status(forModules: modules)
        if install && status == .supported {
            let request = try await AssetInventory.assetInstallationRequest(supporting: modules)
            try await request?.downloadAndInstall()
            return String(describing: await AssetInventory.status(forModules: modules))
        }
        return String(describing: status)
    }

    static func transcribe(_ file: URL, locale: Locale, hints: [String]) async throws -> String {
        let transcriber = SpeechTranscriber(locale: locale, preset: .transcription)
        let analyzer = SpeechAnalyzer(modules: [transcriber])
        if !hints.isEmpty {
            let context = AnalysisContext()
            context.contextualStrings = [.general: hints]
            try await analyzer.setContext(context)
        }
        let audio = try AVAudioFile(forReading: file)
        let reader = Task {
            var text = ""
            for try await result in transcriber.results where result.isFinal {
                text += String(result.text.characters)
            }
            return text
        }
        defer { reader.cancel() }
        try await analyzer.start(inputAudioFile: audio, finishAfterFile: true)
        return try await reader.value
    }
}
