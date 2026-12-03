import Foundation
import AVFoundation
import Speech

private func emit(_ value: [String: Any]) {
    guard let data = try? JSONSerialization.data(withJSONObject: value),
          let text = String(data: data, encoding: .utf8) else { return }
    print(text)
    fflush(stdout)
}

private func microphonePermission() -> String {
    switch AVCaptureDevice.authorizationStatus(for: .audio) {
    case .authorized: return "granted"
    case .denied: return "denied"
    case .restricted: return "restricted"
    case .notDetermined: return "undetermined"
    @unknown default: return "restricted"
    }
}

private func speechPermission() -> String {
    switch SFSpeechRecognizer.authorizationStatus() {
    case .authorized: return "granted"
    case .denied: return "denied"
    case .restricted: return "restricted"
    case .notDetermined: return "undetermined"
    @unknown default: return "restricted"
    }
}

let args = CommandLine.arguments
let locale = args.count > 2 ? args[2] : "ru-RU"
let recognizer = SFSpeechRecognizer(locale: Locale(identifier: locale))
if args.count > 1 && args[1] == "capabilities" {
    emit(["type": "capabilities", "localeSupported": recognizer != nil,
          "available": recognizer?.isAvailable ?? false,
          "onDeviceSupported": recognizer?.supportsOnDeviceRecognition ?? false,
          "microphonePermission": microphonePermission(), "speechPermission": speechPermission()])
    exit(0)
}
if args.count > 1 && args[1] == "request-permissions" {
    func requestSpeech() {
        if SFSpeechRecognizer.authorizationStatus() == .notDetermined {
            SFSpeechRecognizer.requestAuthorization { _ in
                emit(["type": "permissions", "microphonePermission": microphonePermission(), "speechPermission": speechPermission()])
                exit(0)
            }
        } else {
            emit(["type": "permissions", "microphonePermission": microphonePermission(), "speechPermission": speechPermission()])
            exit(0)
        }
    }
    if AVCaptureDevice.authorizationStatus(for: .audio) == .notDetermined {
        AVCaptureDevice.requestAccess(for: .audio) { granted in
            if granted { requestSpeech() }
            else {
                emit(["type": "permissions", "microphonePermission": microphonePermission(), "speechPermission": speechPermission()])
                exit(0)
            }
        }
    } else if microphonePermission() == "granted" { requestSpeech() }
    else {
        emit(["type": "permissions", "microphonePermission": microphonePermission(), "speechPermission": speechPermission()])
        exit(0)
    }
    RunLoop.main.run()
    exit(0)
}
guard args.count >= 4 && args[1] == "start" else {
    emit(["type": "error", "message": "Некорректный запрос распознавания"])
    exit(1)
}
guard microphonePermission() == "granted", speechPermission() == "granted" else {
    emit(["type": "error", "message": "Нет разрешения на микрофон или распознавание речи"])
    exit(1)
}
guard let recognizer = recognizer, recognizer.isAvailable else {
    emit(["type": "error", "message": "Распознавание для выбранного языка недоступно"])
    exit(1)
}
let onDevice = args[3] == "on-device"
if onDevice && !recognizer.supportsOnDeviceRecognition {
    emit(["type": "error", "message": "Локальное распознавание для выбранного языка недоступно"])
    exit(1)
}
let engine = AVAudioEngine()
let request = SFSpeechAudioBufferRecognitionRequest()
if args.count > 4 { request.contextualStrings = Array(args.dropFirst(4)) }
request.requiresOnDeviceRecognition = onDevice
request.shouldReportPartialResults = true
var task: SFSpeechRecognitionTask?
var finished = false
var tapInstalled = false
func finish(_ result: [String: Any]) {
    guard !finished else { return }
    finished = true
    engine.stop()
    if tapInstalled { engine.inputNode.removeTap(onBus: 0); tapInstalled = false }
    request.endAudio()
    task?.cancel()
    emit(result)
    exit(0)
}
task = recognizer.recognitionTask(with: request) { result, error in
    DispatchQueue.main.async {
        if let result = result, result.isFinal {
            finish(["type": "success", "text": result.bestTranscription.formattedString])
        } else if let error = error {
            finish(["type": "error", "message": error.localizedDescription])
        } else if let result = result {
            emit(["type": "partial", "text": result.bestTranscription.formattedString])
        }
    }
}
let input = engine.inputNode
let format = input.outputFormat(forBus: 0)
guard format.sampleRate > 0 && format.channelCount > 0 else {
    finish(["type": "error", "message": "Микрофон недоступен"])
    exit(1)
}
input.installTap(onBus: 0, bufferSize: 1024, format: format) { buffer, _ in request.append(buffer) }
tapInstalled = true
engine.prepare()
do {
    try engine.start()
    emit(["type": "listening"])
} catch {
    finish(["type": "error", "message": error.localizedDescription])
}
DispatchQueue.global(qos: .userInitiated).async {
    while let line = readLine() {
        if line == "stop" {
            DispatchQueue.main.async {
                guard !finished else { return }
                engine.stop()
                if tapInstalled { input.removeTap(onBus: 0); tapInstalled = false }
                request.endAudio()
            }
            return
        }
    }
    DispatchQueue.main.async { finish(["type": "error", "message": "Соединение с приложением закрыто"]) }
}
RunLoop.main.run()
