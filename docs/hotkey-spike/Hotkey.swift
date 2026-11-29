import AppKit
import Carbon
import Foundation

let logPath = "/private/tmp/assister-t03/events.log"
func log(_ message: String) {
    let line = "\(Date().timeIntervalSince1970) \(message)\n"
    if !FileManager.default.fileExists(atPath: logPath) { FileManager.default.createFile(atPath: logPath, contents: nil) }
    if let file = FileHandle(forWritingAtPath: logPath) {
        file.seekToEndOfFile()
        file.write(Data(line.utf8))
        file.closeFile()
    }
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    var window: NSWindow!
    var label: NSTextField!
    var keys = [EventHotKeyRef]()
    var handler: EventHandlerRef?

    func applicationDidFinishLaunching(_ notification: Notification) {
        window = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 540, height: 220), styleMask: [.titled, .closable], backing: .buffered, defer: false)
        window.title = "Assister — тест горячих клавиш"
        label = NSTextField(wrappingLabelWithString: "Регистрация…")
        label.frame = NSRect(x: 25, y: 35, width: 490, height: 150)
        window.contentView?.addSubview(label)
        window.center()
        window.makeKeyAndOrderFront(nil)
        NSApp.activate(ignoringOtherApps: true)

        var event = EventTypeSpec(eventClass: OSType(kEventClassKeyboard), eventKind: UInt32(kEventHotKeyPressed))
        let handlerStatus = InstallEventHandler(GetApplicationEventTarget(), { _, event, context in
            guard let event, let context else { return OSStatus(eventNotHandledErr) }
            var identity = EventHotKeyID()
            let status = GetEventParameter(event, EventParamName(kEventParamDirectObject), EventParamType(typeEventHotKeyID), nil, MemoryLayout<EventHotKeyID>.size, nil, &identity)
            guard status == noErr, identity.signature == OSType(0x41533330) else { return OSStatus(eventNotHandledErr) }
            let name = identity.id == 1 ? "primary" : "backup"
            log("received=\(name)")
            let app = Unmanaged<AppDelegate>.fromOpaque(context).takeUnretainedValue()
            app.label.stringValue += "\nПолучено: \(name)"
            return noErr
        }, 1, &event, Unmanaged.passUnretained(self).toOpaque(), &handler)
        log("handler=\(handlerStatus)")
        let combinations: [(String, UInt32, UInt32)] = [
            ("primary", UInt32(kVK_ANSI_N), UInt32(optionKey | cmdKey)),
            ("backup", UInt32(kVK_F12), UInt32(controlKey | optionKey | cmdKey))
        ]
        var lines = [String]()
        for (index, combination) in combinations.enumerated() {
            var ref: EventHotKeyRef?
            let id = EventHotKeyID(signature: OSType(0x41533330), id: UInt32(index + 1))
            let result = RegisterEventHotKey(combination.1, combination.2, id, GetApplicationEventTarget(), 0, &ref)
            log("registration=\(combination.0) status=\(result)")
            if let ref { keys.append(ref) }
            lines.append("\(combination.0): \(result)")
        }
        label.stringValue = "Регистрация (0 — успех):\n" + lines.joined(separator: "\n") + "\n\nПерейдите в Finder и нажмите ⌥⌘N, затем ⌃⌥⌘F12."
    }
    func applicationWillTerminate(_ notification: Notification) {
        for key in keys { UnregisterEventHotKey(key) }
        if let handler { RemoveEventHandler(handler) }
        log("terminated")
    }
    func applicationShouldTerminateAfterLastWindowClosed(_ sender: NSApplication) -> Bool { true }
}
let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.regular)
app.run()
