import Foundation
import Speech
let locales = SFSpeechRecognizer.supportedLocales()
for id in ["ru-RU", "zz-ZZ"] {
    let locale = Locale(identifier: id)
    let recognizer = SFSpeechRecognizer(locale: locale)
    print("\(id): listed=\(locales.contains(locale)) recognizer=\(recognizer != nil) resolved=\(recognizer?.locale.identifier ?? "none") available=\(recognizer?.isAvailable ?? false)")
}
