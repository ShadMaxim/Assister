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

        listenForCommands()
        if !isOptionSpaceProbe && CommandLine.arguments.contains("--hotkey-disabled") {
            send("disabled")
        } else {
            registerHotKey(isOptionSpaceProbe: isOptionSpaceProbe)
        }
        NSApplication.shared.run()
    }

    private func registerHotKey(isOptionSpaceProbe: Bool = false) {
        guard hotKey == nil else { send("registered"); return }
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
            return
        }
        hotKey = reference
        send("registered")
    }

    private func unregisterHotKey() {
        if let hotKey { UnregisterEventHotKey(hotKey) }
        hotKey = nil
        send("disabled")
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
                if line == "hotkey=on" {
                    DispatchQueue.main.async { self?.registerHotKey() }
                } else if line == "hotkey=off" {
                    DispatchQueue.main.async { self?.unregisterHotKey() }
                } else if line.hasPrefix("restore="), let processId = Int32(String(line.dropFirst("restore=".count))) {
                    DispatchQueue.main.async { self?.restoreFocus(processId: processId) }
                }
            }
        }
    }

    private func installStatusItem() {
        let item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        item.button?.image = Self.menuBarImage()
        item.button?.toolTip = "Ritm"
        item.button?.setAccessibilityLabel("Ritm")
        item.button?.target = self
        item.button?.action = #selector(toggleMenu)
        statusItem = item
    }

    /// Монохромная R из иконки Ritm (design/icon/ritm-mark.svg); шаблон перекрашивается под строку меню.
    private static func menuBarImage() -> NSImage {
        let image = NSImage(size: NSSize(width: 16, height: 18), flipped: true) { _ in
            guard let context = NSGraphicsContext.current?.cgContext else { return false }
            // Буква занимает 51×57 единиц исходной сетки 100×100, здесь — 14 pt по высоте.
            let scale: CGFloat = 14 / 57
            context.translateBy(x: (16 - 51 * scale) / 2 - 30 * scale, y: 2 - 22 * scale)
            context.scaleBy(x: scale, y: scale)
            let path = CGMutablePath()
            path.move(to: CGPoint(x: 35, y: 74))
            path.addLine(to: CGPoint(x: 35, y: 27))
            path.addLine(to: CGPoint(x: 52, y: 27))
            path.addArc(center: CGPoint(x: 52, y: 39), radius: 12, startAngle: -.pi / 2, endAngle: .pi / 2, clockwise: false)
            path.addLine(to: CGPoint(x: 35, y: 51))
            path.move(to: CGPoint(x: 51, y: 51))
            path.addLine(to: CGPoint(x: 66, y: 74))
            context.setStrokeColor(NSColor.black.cgColor)
            context.setFillColor(NSColor.black.cgColor)
            context.setLineWidth(9)
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.addPath(path)
            context.strokePath()
            context.fillEllipse(in: CGRect(x: 71, y: 22, width: 10, height: 10))
            return true
        }
        image.isTemplate = true
        image.accessibilityDescription = "Ritm"
        return image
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
