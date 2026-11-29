import AVFoundation
import Speech
print("microphone=\(AVCaptureDevice.authorizationStatus(for: .audio).rawValue)")
print("speech=\(SFSpeechRecognizer.authorizationStatus().rawValue)")
