import AppKit
import Carbon
import Foundation

private let success: OSStatus = 0
private let duplicateHotKey: OSStatus = -9878

private func send(_ line: String) {
    print(line)
    fflush(stdout)
}

final class HotKeyDelegate {
    private var hotKey: EventHotKeyRef?
    private var handler: EventHandlerRef?
    private var statusItem: NSStatusItem?

    func run() {
        let isOptionSpaceProbe = CommandLine.arguments.contains("--probe-option-space")
        NSApplication.shared.setActivationPolicy(.accessory)
        if !isOptionSpaceProbe { installStatusItem() }
        var type = EventTypeSpec(eventClass: OSType(kEventClassKeyboard), eventKind: UInt32(kEventHotKeyPressed))
        let handlerStatus = InstallEventHandler(
            GetApplicationEventTarget(),
            { _, _, context in
                guard let context else { return OSStatus(eventNotHandledErr) }
                let delegate = Unmanaged<HotKeyDelegate>.fromOpaque(context).takeUnretainedValue()
                delegate.didPressHotKey()
                return success
            },
            1,
            &type,
            Unmanaged.passUnretained(self).toOpaque(),
            &handler,
        )
        guard handlerStatus == success else {
            send("error=handler:\(handlerStatus)")
            return
        }

        var reference: EventHotKeyRef?
        let id = EventHotKeyID(signature: OSType(0x4153484B), id: 1)
        let status = RegisterEventHotKey(
            UInt32(isOptionSpaceProbe ? kVK_Space : kVK_ANSI_N),
            UInt32(isOptionSpaceProbe ? optionKey : optionKey | cmdKey),
            id,
            GetApplicationEventTarget(),
            UInt32(kEventHotKeyExclusive),
            &reference,
        )
        guard status == success, let reference else {
            send(status == duplicateHotKey ? "conflict=\(status)" : "error=register:\(status)")
            cleanup()
            return
        }
        hotKey = reference
        send("registered")
        listenForCommands()
        NSApplication.shared.run()
    }

    private func didPressHotKey() {
        let processId = NSWorkspace.shared.frontmostApplication?.processIdentifier
        send(processId.map { "event=\($0)" } ?? "event")
    }

    private func restoreFocus(processId: Int32) {
        NSRunningApplication(processIdentifier: processId)?.activate(options: [.activateIgnoringOtherApps])
    }

    private func listenForCommands() {
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            while let line = readLine() {
                guard line.hasPrefix("restore="), let processId = Int32(String(line.dropFirst("restore=".count))) else { continue }
                DispatchQueue.main.async { self?.restoreFocus(processId: processId) }
            }
        }
    }

    private func installStatusItem() {
        let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        item.button?.title = "✓"
        item.button?.toolTip = "Assister"
        item.button?.target = self
        item.button?.action = #selector(toggleMenu)
        statusItem = item
    }

    @objc private func toggleMenu() {
        guard let button = statusItem?.button, let screen = button.window?.screen else { return }
        let rect = button.window!.convertToScreen(button.convert(button.bounds, to: nil))
        send("menu=\(Int(rect.maxX)),\(Int(screen.frame.height - rect.minY))")
    }

    deinit { cleanup() }

    private func cleanup() {
        if let hotKey { UnregisterEventHotKey(hotKey) }
        if let handler { RemoveEventHandler(handler) }
        hotKey = nil
        handler = nil
        if let statusItem { NSStatusBar.system.removeStatusItem(statusItem) }
        statusItem = nil
    }
}

HotKeyDelegate().run()
